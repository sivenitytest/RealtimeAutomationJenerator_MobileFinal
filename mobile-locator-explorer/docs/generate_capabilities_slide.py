#!/usr/bin/env python3
"""Generate a one-slide PPT for Mobile Locator Explorer capabilities."""
import sys
from pathlib import Path

deps = Path(__file__).resolve().parent.parent / "presentation_deps"
sys.path.insert(0, str(deps))

from pptx import Presentation
from pptx.util import Inches, Pt
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN

OUT = Path(__file__).resolve().parent / "Mobile_Locator_Explorer_Capabilities.pptx"

TITLE = "Mobile Locator Explorer"
SUBTITLE = (
    "Appium-native desktop utility for locator discovery, recording, "
    "and AI-assisted Kotlin automation"
)

BULLETS = [
    ("Live UI capture", "Connect via Appium; snapshot screen + hierarchy—no Layout Inspector."),
    ("Locator intelligence", "Ranked locators (id → accessibility → UiAutomator → XPath); duplicate-id flags."),
    ("Session timeline", "Scrub past captures in one session; export XML, CSV, and JSON snapshots."),
    ("Record → Kotlin", "Tap, text, asserts, waits, scroll-to-id—export Appium test drafts."),
    ("Project-aware codegen", "Analyze automation repo; reuse pages, helpers, Config.resourceId."),
    ("AI authoring", "Generate Code, Refactor, Apply prompt, Add Step (Gemini or Cursor + index)."),
    ("Flow Optimizer (POM)", "Recorded flows → page objects + thin tests; add each page individually."),
    ("Validate on device", "Replay selected Kotlin on live session; Debug assistant on failures."),
    ("Project workspace", "Edit/save page & test files; Test Generator from steps or BDD-style input."),
]


def main() -> None:
    prs = Presentation()
    prs.slide_width = Inches(13.333)
    prs.slide_height = Inches(7.5)
    slide = prs.slides.add_slide(prs.slide_layouts[6])

    title_box = slide.shapes.add_textbox(Inches(0.5), Inches(0.35), Inches(12.3), Inches(0.9))
    p = title_box.text_frame.paragraphs[0]
    p.text = TITLE
    p.font.size = Pt(32)
    p.font.bold = True
    p.font.color.rgb = RGBColor(0, 32, 96)

    sub_box = slide.shapes.add_textbox(Inches(0.5), Inches(1.15), Inches(12.3), Inches(0.55))
    sp = sub_box.text_frame.paragraphs[0]
    sp.text = SUBTITLE
    sp.font.size = Pt(14)
    sp.font.color.rgb = RGBColor(64, 64, 64)

    body = slide.shapes.add_textbox(Inches(0.55), Inches(1.85), Inches(12.2), Inches(5.2))
    body_tf = body.text_frame
    body_tf.word_wrap = True

    for i, (head, desc) in enumerate(BULLETS):
        para = body_tf.paragraphs[0] if i == 0 else body_tf.add_paragraph()
        para.space_after = Pt(4)
        r1 = para.add_run()
        r1.text = f"{head} — "
        r1.font.bold = True
        r1.font.size = Pt(12)
        r1.font.color.rgb = RGBColor(0, 51, 102)
        r2 = para.add_run()
        r2.text = desc
        r2.font.bold = False
        r2.font.size = Pt(12)
        r2.font.color.rgb = RGBColor(40, 40, 40)

    footer = slide.shapes.add_textbox(Inches(0.5), Inches(7.05), Inches(12.3), Inches(0.35))
    fp = footer.text_frame.paragraphs[0]
    fp.text = "Stack: Appium 2 · UiAutomator2 · Kotlin/Appium · Gemini / Cursor AI"
    fp.font.size = Pt(10)
    fp.font.color.rgb = RGBColor(128, 128, 128)
    fp.alignment = PP_ALIGN.RIGHT

    prs.save(OUT)
    print(f"Wrote {OUT}")


if __name__ == "__main__":
    main()