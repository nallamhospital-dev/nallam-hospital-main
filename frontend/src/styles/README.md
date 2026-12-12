# Styles

`prototype/` holds the demo's own style sheets, copied byte for byte from
`reference/prototype/assets/css/` (D-029). They are imported in `main.tsx` in the demo's order, so
every screen looks exactly like the demo. Do not edit them; a change to the look goes into `app.css`
(loaded last), or the files are re-copied from a newer demo.

`app.css` holds the few rules the production app needs that the demo does not have.
