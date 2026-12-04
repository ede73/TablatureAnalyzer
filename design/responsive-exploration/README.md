# Tablature Analyzer responsive screen exploration

Open the SVG files directly in Safari for scalable previews. Desktop Tab, Scales, and Chords use the actual app screenshots in `docs/screenshots/`. Phone and tablet screens are editable vector concepts.

## Review files

- [All five form factors and 15 screens](TablatureAnalyzer-UX-exploration-v2.svg) · [PNG overview](TablatureAnalyzer-UX-exploration-v2.png)
- [Desktop · 1381 × 1314](desktop-1381x1314.svg)
- [Phone · landscape · 896 × 414](phone-landscape-896x414.svg)
- [Phone · portrait · 393 × 852](phone-portrait-393x852.svg)
- [Tablet · landscape · 1280 × 800](tablet-landscape-1280x800.svg)
- [Tablet · portrait · 834 × 1194](tablet-portrait-834x1194.svg)

## Geometry acceptance rule

A six-string system has equal, fixed spacing within each device class across Tab, Scales, and Chords. Orientation and available height must not stretch or compress it. Wider layouts may add horizontal room; additional height is used for complete systems or scrolling. See [`../../TABLATURE_LAYOUT_RULES.md`](../../TABLATURE_LAYOUT_RULES.md).

Regenerate the SVGs with `python3 design/responsive-exploration/generate.py`. The desktop screenshots are read from `docs/screenshots/{tab,scales,chords}.jpg`.
