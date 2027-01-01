# Caption Accuracy (en-IN)

Live captions show what Arjun heard, in Indian English (en-IN). They are
the fastest way for a user to spot a misheard command before it runs, so
caption quality is a safety feature, not decoration.

## Principles

- Show partial captions while the user is still speaking; do not wait for
  the final transcript.
- Keep the final transcript visible until the action completes, so the
  user can compare what they said with what happened.
- Mark low-confidence words visually (for example with an underline)
  instead of silently guessing a different word.
- Never rewrite numbers, names, or app names into "nicer" forms. If the
  user said "WhatsApp", the caption must not show a different app.

## Common en-IN trouble spots

- App and contact names spoken with Hindi or Marathi pronunciation.
- Mixed-language commands, such as an English verb with a Hindi noun.
- Numbers spoken digit by digit versus as a full number.
- Background classroom or traffic noise clipping the first word.

## Testing

Read a fixed list of twenty commands covering app names, contact names,
numbers, and mixed-language phrases. Score exact matches, harmless
differences (capitalisation), and meaning-changing errors separately.
Only meaning-changing errors block a release.

## Privacy

Captions are for the person holding the phone. Do not store transcripts
by default, and never include another person's speech in a bug report.
