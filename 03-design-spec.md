# ChatMate: Design spec

Live mockups: https://claude.ai/artifact/GrgskVqeB64qoKmREEhLGz

## Style
Dark, clean, Instagram-style message layout. Original name, logo and colors.

## Colors
| Use | Color |
| --- | --- |
| Background | #000000 |
| Surface / input fields | #121212 |
| Received bubble, header divider | #262626 |
| Borders | #363636 |
| Sent bubble, accent, buttons | #4B48D6 |
| Text | #F5F5F5 |
| Hint text | #A8A8A8 |

## Type
Inter. App name and headings semi-bold; body 15 px; timestamps 12 px.

## Screens (390 x 844 reference)
1. **Login**: app name centered, email and password fields (10 px radius), full-width Log in button.
2. **Chat**
   - Header: round avatar with heart icon, name "My love", "Active now"
   - Bubbles: 22 px radius, max width about 260 px, date label centered
   - Voice bubble: play button, waveform, duration
   - Photo bubble: rounded 20 px
   - Input pill: camera (accent circle), message field, mic, gallery, attach;
     mic changes to Send while typing
3. **Fingerprint lock**: avatar, "ChatMate is locked", large outlined fingerprint button, "Touch the sensor to open".
4. **Notification**: contentless card with app icon, "ChatMate, now", and the text "New message".

## Rules
- Notification never shows sender or message text
- Touch targets at least 44 px
- Show loading, empty, offline and retry states
