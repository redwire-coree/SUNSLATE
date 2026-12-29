# Components, motion and feedback

See them live in the app: Settings, then Component gallery.

| Component | Code | Variants and states | Accessibility |
|---|---|---|---|
| Buttons | Ui.primary / button / tertiary / destructive | disabled, loading (Ui.busy) | at least 48dp |
| Choice chips | Ui.chips, FlowLayout | selected shows a tick | wraps, never clips |
| Rows | Ui.item | open, done, needs attention | check circle reports as a checkbox |
| Sheets | Ui.sheet, Ui.confirm | inline error (Ui.error) | headings; errors are announced |
| Message bar | MainActivity.notice | plain, with Undo | polite live region; one at a time |
| Empty state | Ui.empty | picture, text, one action | picture is hidden from screen readers |
| Navigation | GooNav | selected destination | real focusable items |

Motion (Design.kt): 140ms quick, 240ms base, 380ms emphasis. All of it stops when Android's
"Remove animations" is on. Vibration can be turned off; the completion sound is off by default and
stays silent unless the ringer is on.

## Known limits
- At 200% font size the bottom navigation labels spill past the pill.
- Screen reader use and real-device performance have not been tested by a person.
- Date and time pickers are the system ones.
