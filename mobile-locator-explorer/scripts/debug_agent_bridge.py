#!/usr/bin/env python3
"""
Long-lived Cursor SDK bridge for Mobile Locator Explorer.
Uses Agent.prompt per message (same path as cursor_refactor_oneshot) — no Agent.create at connect.
stdin:  one JSON object per line — {"instruction","errors","kotlin","type":"message"|"shutdown"}
stdout: JSON lines — ready | text | done | error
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
    try:
        import truststore

        truststore.inject_into_ssl()
    except ImportError:
        pass


def build_prompt(req: dict, cwd: str) -> str:
    parts = [
        "You are debugging mobile automation Kotlin (Appium/TestNG) in this repository.",
        f"Project root (you may read and edit files here): {cwd}",
        "Fix tests, page objects, utils, and config as needed when the user asks.",
    ]
    kotlin = (req.get("kotlin") or "").strip()
    if kotlin:
        parts.append("Generated Kotlin under review:\n```kotlin\n" + kotlin + "\n```")
    errors = (req.get("errors") or "").strip()
    if errors:
        parts.append("Errors / logs / stack traces:\n```\n" + errors + "\n```")
    steps = (req.get("stepsSummary") or "").strip()
    if steps:
        parts.append("Recorded steps context:\n" + steps)
    index = (req.get("projectIndexSummary") or "").strip()
    if index:
        parts.append("Indexed framework:\n" + index)
    instruction = (req.get("instruction") or "").strip()
    parts.append("User instruction:\n" + instruction)
    return "\n\n".join(parts)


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
                "Cursor rejected the API key (401). Create a key at "
                "cursor.com/dashboard → API Keys, Save project settings."
            )
        body = e.read().decode("utf-8", errors="replace")[:200]
        return f"Cursor API key check failed (HTTP {e.code}): {body}"
    except Exception:
        return None


def validate_cursor_api_key(api_key: str) -> str | None:
    if api_key in ("", "your-key", "REPLACE_ME"):
        return "CURSOR_API_KEY missing — paste crsr_... or grok_... in Project settings."
    if api_key.startswith("AIza"):
        return "This looks like a Gemini key — use the Gemini API key field instead."
    if api_key.startswith("grok_"):
        return None
    if api_key.startswith("crsr_"):
        return _validate_crsr_via_me(api_key)
    return None


def format_sdk_error(exc: BaseException) -> str:
    return str(exc)


def models_to_try(api_key: str) -> list[str]:
    return ["composer-2.5", "auto"]


def prefer_cloud_api(api_key: str) -> bool:
    if api_key.startswith("grok_"):
        return True
    return os.environ.get("CURSOR_FORCE_CLOUD", "").strip().lower() in ("1", "true", "yes")


def should_use_cloud_fallback(exc: BaseException) -> bool:
    msg = str(exc).lower()
    return "network" in msg or "request failed" in msg


def api_key_hint() -> str:
    return (
        "Try Backend → Cursor (API chat) instead of Cursor SDK.\n"
        "Corporate Mac: python3.10 -m pip install truststore; restart the app.\n"
        "Set SSL_CERT_FILE or NODE_EXTRA_CA_CERTS to your company CA bundle.\n"
        "Ensure VPN/firewall allows HTTPS to Cursor (api.cursor.com / api2.cursor.sh)."
    )


def network_hint() -> str:
    import urllib.request

    configure_ssl()
    try:
        urllib.request.urlopen("https://api2.cursor.sh/", timeout=15)
        return ""
    except Exception as e:
        err = str(e)
        lines = ["Python could not reach Cursor over HTTPS:", err]
        if "CERTIFICATE" in err.upper() or "SSL" in err.upper():
            lines.append("Run: python3.10 -m pip install truststore")
            lines.append("Or: Applications/Python 3.10/Install Certificates.command")
        return "\n".join(lines)


def _api_json(api_key: str, method: str, url: str, body: dict | None = None, timeout: int = 120) -> dict:
    import urllib.error
    import urllib.request

    configure_ssl()
    headers = {"Authorization": f"Bearer {api_key}", "Accept": "application/json"}
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        raw = resp.read().decode("utf-8", errors="replace")
        return json.loads(raw) if raw.strip() else {}


def cloud_agent_prompt(api_key: str, text: str, max_wait_sec: int = 900) -> tuple[str, str]:
    prompt_text = text[:180_000] if len(text) > 180_000 else text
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
    while time.time() < deadline:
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
    raise TimeoutError("Cloud agent timed out")


def local_sdk_prompt(api_key: str, prompt: str, cwd: str) -> tuple[str, str]:
    from cursor_sdk import Agent, AgentOptions, LocalAgentOptions

    last_exc: BaseException | None = None
    for model_id in models_to_try(api_key):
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
            msg = str(e).lower()
            if "network" in msg or "request failed" in msg or getattr(e, "status", 0) in (500, 502, 503, 504):
                continue
            raise
    raise last_exc if last_exc is not None else RuntimeError("Local Agent.prompt failed")


def run_agent_prompt(api_key: str, prompt: str, cwd: str) -> tuple[str, str]:
    if prefer_cloud_api(api_key):
        return cloud_agent_prompt(api_key, prompt)
    try:
        return local_sdk_prompt(api_key, prompt, cwd)
    except Exception as local_err:
        if should_use_cloud_fallback(local_err):
            return cloud_agent_prompt(api_key, prompt)
        raise


def main() -> int:
    configure_ssl()
    if sys.version_info < (3, 10):
        emit({
            "type": "error",
            "message": f"Python 3.10+ required (found {sys.version_info.major}.{sys.version_info.minor})",
        })
        return 1

    if len(sys.argv) < 2:
        emit({"type": "error", "message": "Usage: debug_agent_bridge.py <project_root>"})
        return 1

    cwd = str(Path(sys.argv[1]).resolve())
    api_key = os.environ.get("CURSOR_API_KEY", "").strip()
    if not api_key:
        emit({"type": "error", "message": "Set CURSOR_API_KEY in Project settings or environment"})
        return 1

    key_err = validate_cursor_api_key(api_key)
    if key_err:
        emit({"type": "error", "message": key_err})
        return 1

    emit({"type": "ready", "cwd": cwd})

    try:
        for line in sys.stdin:
            line = line.strip()
            if not line:
                continue
            req = json.loads(line)
            if req.get("type") == "shutdown":
                break
            prompt = build_prompt(req, cwd)
            try:
                text, backend = run_agent_prompt(api_key, prompt, cwd)
                if text:
                    emit({"type": "text", "delta": text})
                emit({"type": "done", "status": backend, "result": text})
            except Exception as e:
                msg = format_sdk_error(e)
                hint = network_hint()
                if hint:
                    msg = f"{msg}\n\n{hint}"
                elif "network" in msg.lower():
                    msg = f"{msg}\n\n{api_key_hint()}"
                emit({"type": "error", "message": msg})
    except Exception as e:
        emit({"type": "error", "message": str(e)})
        return 1

    return 0


if __name__ == "__main__":
    sys.exit(main())