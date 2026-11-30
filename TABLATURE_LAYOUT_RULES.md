# Tablature layout rules

These rules are hard constraints for the tablature renderer and every responsive design. Treat them as acceptance criteria, not styling suggestions.

## Fixed string geometry

- A tablature system has six strings, and the vertical distance between every adjacent pair of strings is identical.
- Within a device class, use the same string spacing in every screen, orientation, and app view. Tab, Scales, and Chords must not independently change the tablature's vertical geometry.
- Do not scale the tablature vertically to fill available space, compress it to fit a shorter viewport, or make it taller on another screen. Do not distort the six-string layout.
- When the available viewport is taller, preserve the same tab-system height and spacing; use the remaining space for additional complete tab systems, other content, or scrolling.
- In landscape, a tab system may grow horizontally to use available width. Horizontal expansion must not change its height or the spacing between strings.
- The landscape tablature shown in the supplied reference is the visual baseline: every view in the same device class uses that same six-string height and string spacing. A wider screen gives the tab more horizontal room; it must never make the strings closer together or farther apart.
- Keep fret/note positions aligned to the same six string lines. Any continuation or additional system must preserve the same geometry for that device class.

## Device-class consistency

- Establish a deliberate string-to-string spacing for each device class (phone, tablet, desktop) and keep it consistent across all three app views and all screens in that class.
- Different device classes may use different fixed spacing to suit their physical display and viewing distance. That is a class-level choice, not a per-screen or per-viewport adjustment.
- The supplied landscape phone and tablet references demonstrate this invariant: additional width is available for more horizontal tablature, while the six-string system remains the same height and evenly spaced.

## Review checklist

Before accepting a tablature screen or renderer change, verify:

1. There are six string lines, with equal vertical gaps.
2. The screen did not alter the device class's established string spacing or system height, including when orientation changes.
3. Resizing wider adds horizontal room only; it does not stretch the system vertically.
4. Extra vertical room is handled by more systems or scrolling, never by enlarging one system arbitrarily.
5. Tab, Scales, and Chords screens in the same device class use the same tablature geometry.
