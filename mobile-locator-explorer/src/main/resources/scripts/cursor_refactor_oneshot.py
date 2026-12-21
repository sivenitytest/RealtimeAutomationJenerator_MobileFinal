#!/usr/bin/env python3
"""
One-shot Cursor SDK call for editor-only Kotlin refactor (no file edits).
stdin: one JSON object — {"system":"...","user":"..."}
stdout: one JSON object — {"text":"...","status":"...","error":""}
"""
from __future__ import annotations

import json
import os
import sys
import time
from pathlib import Path


def emit(obj: dict) -> None:
    print(json.dumps(obj, ensure_ascii=False), flush=True)


def configure_ssl() -> None:
    """Use macOS Keychain CAs (corporate VPN proxies) when truststore is installed."""
    try:
        import truststore

        truststore.inject_into_ssl()
    except ImportError:
        pass


def _validate_crsr_via_me(api_key: str) -> str | None:
    import urllib.error
    import urllib.request

    configure_ssl()
    req = urllib.request.Request(
        "https://api.cursor.com/v1/me",
        headers={"Authorization": f"Bearer {api_key}"},
        method="GET",
    )
    try:
        urllib.request.urlopen(req, timeout=25)
        return None
    except urllib.error.HTTPError as e:
        if e.code == 401:
            return (
                "Cursor rejected the API key (401 Unauthorized). "
                "Create a new key at cursor.com/dashboard → API Keys (Legacy API Keys), "
                "copy the full token once, and Save settings."
            )
        if e.code == 403:
            return (
                "Cursor API key forbidden (403). "
                "Your account may need permission for Cloud Agents / SDK — ask your Cursor admin."
            )
        body = e.read().decode("utf-8", errors="replace")[:200]
        return f"Cursor API key check failed (HTTP {e.code}): {body}"
    except Exception:
        return None


def validate_cursor_api_key(api_key: str) -> str | None:
    """Returns an error message if the key is clearly wrong; None if OK to proceed."""
    if api_key in ("", "your-key", "REPLACE_ME"):
        return (
            "CURSOR_API_KEY is missing or still a placeholder. "
            "Paste a Cursor API key (crsr_... or grok_...) in Project settings → Cursor API key."
        )
    if api_key.startswith("AIza"):
        return (
            "This looks like a Google Gemini key — put it under Gemini API key, not Cursor."
        )
    # Org / agent worker keys (grok_...) — validated by cursor-sdk on Agent.prompt.
    if api_key.startswith("grok_"):
        return None
    if api_key.startswith("crsr_"):
        return _validate_crsr_via_me(api_key)
    return None


def format_sdk_error(exc: BaseException) -> str:
    parts = [str(exc)]
    for attr in ("code", "status", "status_code", "request_id", "proto_error_code", "retry_after"):
        val = getattr(exc, attr, None)
        if val is not None and val != "":
            parts.append(f"{attr}={val}")
    cause = getattr(exc, "__cause__", None)
    if cause and cause is not exc:
        parts.append(f"cause={cause}")
    return "\n".join(parts)


def models_to_try(api_key: str) -> list[str]:
    if api_key.startswith("grok_"):
        # Worker/org keys may reject model=auto with HTTP 500 — try composer-2.5 first.
        return ["composer-2.5", "auto"]
    return ["composer-2.5", "auto"]


def prefer_cloud_api(api_key: str) -> bool:
    if api_key.startswith("grok_"):
        return True
    return os.environ.get("CURSOR_FORCE_CLOUD", "").strip() in ("1", "true", "yes")


def should_use_cloud_fallback(exc: BaseException) -> bool:
    return should_retry_model(exc) or "network" in str(exc).lower()


def should_retry_model(exc: BaseException) -> bool:
    status = getattr(exc, "status", None) or getattr(exc, "status_code", None)
    if status in (500, 502, 503, 504, 429):
        return True
    if getattr(exc, "is_retryable", False):
        return True
    msg = str(exc).lower()
    return "network request failed" in msg or "high demand" in msg


def api_key_hint() -> str:
    key = os.environ.get("CURSOR_API_KEY", "").strip()
    hint = validate_cursor_api_key(key)
    if hint:
        return hint
    return (
        "Python HTTPS OK; Agent.prompt uses the bundled Node bridge (cursor-sdk-bridge).\n"
        "Corporate Mac: python3.10 -m pip install truststore; restart the app.\n"
        "If it still fails: export SSL_CERT_FILE=/path/to/company-ca.pem and restart, or set "
        "NODE_EXTRA_CA_CERTS to the same file.\n"
        "grok_ keys use Cursor Cloud Agents API (no local Node bridge). Wait up to ~15 minutes for large prompts.\n"
        "Ensure your account can use Cloud Agents; ask Cursor admin if create-agent returns 403."
    )


def _api_json(
    api_key: str,
    method: str,
    url: str,
    body: dict | None = None,
    timeout: int = 120,
) -> dict:
    import urllib.error
    import urllib.request

    configure_ssl()
    headers = {
        "Authorization": f"Bearer {api_key}",
        "Accept": "application/json",
    }
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            return json.loads(raw) if raw.strip() else {}
    except urllib.error.HTTPError as e:
        err_body = e.read().decode("utf-8", errors="replace")[:500]
        raise RuntimeError(f"Cursor Cloud API HTTP {e.code} for {url}: {err_body}") from e


def cloud_agent_prompt(api_key: str, text: str, max_wait_sec: int = 900) -> tuple[str, str]:
    """No-repo cloud agent — works with grok_ and crsr_ keys; no local Node bridge."""
    prompt_text = text
    if len(prompt_text) > 180_000:
        prompt_text = prompt_text[:180_000] + "\n\n[Prompt truncated for API size limits.]"

    create = _api_json(
        api_key,
        "POST",
        "https://api.cursor.com/v1/agents",
        {
            "prompt": {"text": prompt_text},
            "mode": "agent",
            "autoCreatePR": False,
            "skipReviewerRequest": True,
        },
        timeout=180,
    )
    agent_id = (create.get("agent") or {}).get("id")
    run_id = (create.get("run") or {}).get("id")
    if not agent_id or not run_id:
        raise RuntimeError(f"Unexpected create-agent response: {create}")

    deadline = time.time() + max_wait_sec
    started = time.time()
    poll = 0
    while time.time() < deadline:
        poll += 1
        if poll == 1 or poll % 4 == 0:
            elapsed = int(time.time() - started)
            emit({"progress": f"Cloud agent: waiting for result… ({elapsed}s)"})
        run_data = _api_json(
            api_key,
            "GET",
            f"https://api.cursor.com/v1/agents/{agent_id}/runs/{run_id}",
            timeout=60,
        )
        status = str(run_data.get("status", "")).upper()
        if status == "FINISHED":
            result = (run_data.get("result") or "").strip()
            if not result:
                raise RuntimeError("Cloud agent finished with empty result")
            return result, "cloud-agent"
        if status in ("ERROR", "CANCELLED", "EXPIRED"):
            raise RuntimeError(f"Cloud agent run {status}: {run_data}")
        time.sleep(3)
    raise TimeoutError(f"Cloud agent timed out after {max_wait_sec}s (agent={agent_id}, run={run_id})")


def local_sdk_prompt(api_key: str, prompt: str, cwd: str) -> tuple[str, str]:
    from cursor_sdk import Agent, AgentOptions, LocalAgentOptions

    last_exc: BaseException | None = None
    for model_id in models_to_try(api_key):
        emit({"progress": f"Local Cursor agent ({model_id})…"})
        try:
            result = Agent.prompt(
                prompt,
                AgentOptions(
                    api_key=api_key,
                    model=model_id,
                    local=LocalAgentOptions(cwd=cwd),
                ),
            )
            text = (getattr(result, "result", None) or "").strip()
            if not text:
                for attr in ("summary", "text", "output"):
                    text = (getattr(result, attr, None) or "").strip()
                    if text:
                        break
            if not text:
                raise RuntimeError("Local Agent.prompt returned empty output")
            return text, f"local-{model_id}"
        except Exception as e:
            last_exc = e
            if should_retry_model(e):
                continue
            raise
    raise last_exc if last_exc is not None else RuntimeError("Local Agent.prompt failed")


def network_hint() -> str:
    import urllib.request

    configure_ssl()
    try:
        urllib.request.urlopen("https://api2.cursor.sh/", timeout=15)
        return ""
    except Exception as e:
        err = str(e)
        lines = [
            "Python could not reach the Cursor API over HTTPS.",
            f"Underlying error: {err}",
        ]
        upper = err.upper()
        if "CERTIFICATE" in upper or "SSL" in upper:
            lines.append(
                "Corporate SSL: python3.10 -m pip install truststore  (then retry Refactor)"
            )
            lines.append(
                "Also run Applications/Python 3.10/Install Certificates.command if not done yet."
            )
            lines.append(
                "Or set SSL_CERT_FILE=/path/to/company-ca-bundle.pem before starting the app."
            )
            lines.append(
                "If a proxy is required: export HTTPS_PROXY and HTTP_PROXY, then restart the app."
            )
        else:
            lines.append(
                "Check firewall/VPN allows HTTPS to Cursor (api2.cursor.sh). "
                "Verify CURSOR_API_KEY at cursor.com/dashboard → API Keys."
            )
        return "\n".join(lines)


def main() -> int:
    configure_ssl()
    if sys.version_info < (3, 10):
        emit({"error": f"Python 3.10+ required (found {sys.version_info.major}.{sys.version_info.minor})"})
        return 1
    if len(sys.argv) < 2:
        emit({"error": "Usage: cursor_refactor_oneshot.py <project_root>"})
        return 1

    api_key = os.environ.get("CURSOR_API_KEY", "").strip()
    if not api_key:
        emit({"error": "Set CURSOR_API_KEY in Project settings or environment"})
        return 1
    key_err = validate_cursor_api_key(api_key)
    if key_err:
        emit({"error": key_err})
        return 1

    try:
        req = json.loads(sys.stdin.read())
    except json.JSONDecodeError as e:
        emit({"error": f"Invalid JSON stdin: {e}"})
        return 1

    system = (req.get("system") or "").strip()
    user = (req.get("user") or "").strip()
    if not user:
        emit({"error": "Missing user prompt"})
        return 1

    cwd = str(Path(sys.argv[1]).resolve())
    prompt = "\n\n".join(
        part
        for part in [
            system,
            user,
            (
                "CRITICAL: Return ONLY the refactored Kotlin snippet. "
                "Do not edit, create, or delete files in the repository. "
                "No markdown fences unless they wrap the Kotlin output."
            ),
        ]
        if part
    )

    try:
        emit({"progress": "Cursor optimizer: starting…"})
        if prefer_cloud_api(api_key):
            text, model_used = cloud_agent_prompt(api_key, prompt)
            backend = "cloud"
        else:
            try:
                text, model_used = local_sdk_prompt(api_key, prompt, cwd)
                backend = "local"
            except Exception as local_err:
                if not should_use_cloud_fallback(local_err):
                    raise
                text, model_used = cloud_agent_prompt(api_key, prompt)
                backend = "cloud-fallback"
        emit({
            "text": text,
            "status": "ok",
            "model": model_used,
            "backend": backend,
        })
    except Exception as e:
        msg = format_sdk_error(e)
        ssl_hint = network_hint()
        if ssl_hint:
            msg = f"{msg}\n\n{ssl_hint}"
        elif "network" in msg.lower() or "request failed" in msg.lower():
            msg = f"{msg}\n\n{api_key_hint()}"
        emit({"error": msg})
        return 1

    return 0


if __name__ == "__main__":
    sys.exit(main())