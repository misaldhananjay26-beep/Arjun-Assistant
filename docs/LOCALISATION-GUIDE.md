# Localisation and command phrasing

Arjun Assistant is built for Indian users first. Commands should work the way
people actually speak, not only in textbook English.

## Language rules

- Speech recognition defaults to Indian English (en-IN) so names, places and
  app names common in India are recognised more reliably.
- Hinglish phrasing is a first-class input style: mixed Hindi and English in
  one sentence (for example asking to open an app or search for a video)
  should map to the same action as the pure-English phrasing.
- Marathi and Hindi app names, contact names and place names should be
  matched against the device data as written, without forcing transliteration.
- Numbers, dates and times spoken in Indian formats should be parsed in
  context; when a value is ambiguous, ask one short clarifying question.

## Adding a new phrasing

1. Write the natural sentence a user would say, in each supported style.
2. Map it to exactly one action with named slots (app, contact, query).
3. Add a negative example that looks similar but must not trigger the action.
4. Test with live captions visible so recognition mistakes are obvious.

## Quality bar

A command is not "supported" until it has been heard correctly on a real
phone in a normal room, not only typed into a test. Recognition failures
should fail politely: show what was heard and offer the closest action.
