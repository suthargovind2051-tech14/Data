# What was tested

Numbers are the acceptance tests in the specification. **S** = automatic test on the server. **A** = automatic test that uses the app against a real test server. **E** = the release build on Android 8 and Android 14 emulators.

| Tests | About | How |
|---|---|---|
| 1, 2, 3, 6 | Sign up, wrong input, pasted numbers, recovery code | S, A |
| 4, 5 | Two phones, five wrong passwords | S |
| 7, 8, 9 | Friend requests, both at once, nothing private in search | S, A (7) |
| 10, 11 | Seven prices, only Google Maps links | S, E (10) |
| 12, 13, 14 | Estimate, matches past midnight, everyone selected | S, A |
| 15, 16, 18, 19 | Votes show within 10 seconds, late drop-outs, no votes after the start | S, A (15, 16) |
| 17, 20 | Vote from the notification, vote offline | S, A |
| 21 to 25 | Guests, moving, new venue, cancelling, a host who is OUT | S, A (21, 22, 24, 25) |
| 26 to 31 | Cost, all the examples, 30,000 random splits, shares by hand | S, A |
| 32 | The UPI ID only reaches people in the split | S |
| 33 (part) | The QR reads back as exactly the right link | A |
| 35 to 43 | Proof, hidden data removed, sharing a receipt to the app, reject, undo, 404 for strangers, cash, double taps, settled | S, A (35, 37 to 39, 41, 43) |
| 46 to 49, 51, 52, 56 | Who gets which reminder and when, quiet hours, the job stopping for 10 minutes | S |
| 50 | Amount, UPI ID and QR in the reminder, nothing private on a locked screen | A |
| 53, 54, 55 | Backup reminder with the app closed, after a restart, and only once | A, E |
| 57, 59, 64 | 22 screens in light, dark, 320 dp wide and with 200% text, looked at one by one, and the empty and offline states | A |
| 58, 61 | The theme is kept, and the app works with animations removed | A |
| 66 | The APK holds no key, password or database address | Searched every file in it |
| 67 | An update keeps the login | E |
| 68 | A deleted account leaves nothing private behind | S |

## What could not be tested here

These need real phones, real accounts or real people:

- **33, 34:** scanning the QR with Google Pay, PhonePe, Paytm and BHIM, and the "Open UPI app" button. **Do this first.** Scan, check the name and amount, and don't pay.
- **44, 45:** instant notifications through Firebase. The code is there and tested up to Google's door, but it needs your Firebase project.
- **Supabase itself.** The server ran in the same engine Supabase uses, with a normal database, but not in a real Supabase project.
- **60:** a full pass with TalkBack by someone who uses it. Every button has a label and a state.
- **62:** 60 frames a second on a mid-range phone.
- **63:** silence in silent mode, and how the sounds and vibrations feel.
- **65:** three people using it without help.
- Phones that close apps by themselves (Xiaomi, Oppo, Vivo and others). **Profile → Check my reminders** shows what to allow.

## Choices made where the specification was silent or said two things

- The name is CricFy, not PitchIn.
- When a host changes their UPI ID, players are told only if the host also applies it to open bills (section 14.6, not 7.1).
- The app asks for the server address on first start, unless the APK was built with it.
- Without Firebase, the app checks for news every 15 minutes, and match reminders come from the phone.
- Pictures are drawn again by the app, which removes the hidden data. The server then strips the file once more instead of compressing it a second time.
- After a quiet decline, the other person keeps seeing "Requested" for 7 days.
- When a host deletes their account anyway, their unsettled matches are closed and reminders stop.
- With text above 130%, the labels in the bottom bar stop growing so that all five fit. Screen readers read them in full.
- Before Android 13, the whole proof screen is blocked from screenshots, because Android had no way to hide only the recent-apps picture. The pay screen stays open to screenshots there.
