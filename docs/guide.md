# Guide

**English** | [Русский](guide.ru.md)

- **The phone is its own server.** A service keeps the connection: there is no push server. While it runs there is a notification, "Background service", if you have allowed notifications and have not swiped it away. Allow the app to work while the phone sleeps, otherwise messages wait until you open it.
- **The screen closes, the connection does not.** Opening with a fingerprint or a password hides the chats from strangers while messages keep arriving. The "Log out" button closes the database itself: no messages then until you open it again with the password or, if it is turned on, with a fingerprint. The same goes for a restart of the phone.
- **The emblem of three layers is the state of the connection.** Spinning: looking for Tor. Calm: connected. With spikes: Tor is blocked, you need bridges or people nearby.
- **Tap that sign** to open the Tor log and the "Reconnect" button. The app notices a change between Wi‑Fi and the mobile network by itself.
- **Swipe a message sideways** to reply to it. A long press gives reactions, copying and saving to the phone. Disappearing messages and the name of the contact are in the menu that opens when you tap the name.
- **Select words while you write** to make them bold, italic, underlined or struck through: the four styles are in the menu over the selection. There is no other emphasis.
- **A link in a message** opens in the browser, past Tor. Before that the app shows the whole address and asks. An invitation or a link to a channel opens in the app itself.
- **A long press on a chat** pins, hides or deletes it. A hidden one appears when its password is typed into the search across all chats, and is gone as soon as you leave the app; a trip to the camera or to the choice of a file does not count if it takes less than a minute.
- **An invitation filmed from the other person's screen verifies both**, if it is accepted within about two minutes and the answer reaches that phone within about ten. Without the mark on either side, compare the code. With a link, or for somebody already among your contacts, compare the security code: tap the name in the chat, then the line with the shield or the lock. Each of you scans the code of the other.
- **Hold the microphone** while you speak; a short tap turns it into a camera for video circles. Slide up and the recording goes on without your finger, then you can check and trim it. An unfinished one waits in the chat as a draft.
- **Words between two pairs of asterisks**, `**like these**`, stay hidden until somebody taps them.
- **The smile in the message field** opens the emoji, a long press the stickers. For a single emoji typed there the app offers stickers that go with it. "+" under the stickers adds a set from a file `.pwngerStick`, the pencil opens [the page where sets are made](https://pwnger.github.io/stickers/). A set can be sent to a chat like a message.
- **A tap on somebody's sticker** offers to keep it: it goes to "My stickers", the first shelf of the panel. A long press there takes it away again.
- **A checklist** has up to 32 points of 100 characters. Everybody in the chat can tick them, and the faces beside a point show who has.
- **A message can be pinned** for everybody in the chat: it stays on top, and a line in the chat tells who pinned or unpinned it.
- **A tap on the name** on top of a chat leads to its photos, videos, voice messages and files, the earliest first.
- **The paperclip** sends a photo with edits, a video with a choice of quality, any file as it is, and your location. Files up to 256 MB; a break in the connection does not start the transfer again.
- **"View once"** is for photos, videos, voice and places: once closed, it is erased. It does not stop anyone from filming the screen with another phone.
- **Stories for 24 hours** — a photo, a video or a circle for your contacts: a ring around the face in the list of chats. A story is loaded only when somebody opens it, and its author sees who watched it and when. You decide who sees them: everybody, everybody but those marked, or only those marked, one by one and by lists. Replies and reactions go to the chat. A hidden chat hides its stories and its views too.
- **Profile** — a photo with its date and a line of up to 64 characters. Contacts see them, people you know only through a group do not.
- **A location** is coordinates and accuracy, without a map. Whoever taps it chooses the map or the site, which then learns the place.
- **No internet** — phones close to each other exchange over Bluetooth and a shared Wi‑Fi network. A separate switch gathers a crowd into short-lived Wi‑Fi Direct groups, without Bluetooth or an access point. It uses more battery and shows the phone's name to everybody around; checked on a model and on two virtual phones.
- **A backup** is one encrypted file. Only your 24 words open it, and without them nobody can change it or add a message. Disappearing messages, stories, recordings not sent yet and attachments for one viewing are not in it, and before reinstalling the app you have to save a backup yourself.
- **The first start** takes four steps with a progress bar on top: a greeting, from which 24 words you already have bring back an old identity; what to expect from the app, good and bad, with the privacy policy and the terms, whose texts are inside the app; a name, a photo and a line about yourself, all optional; a password and the 24 words. Nothing is written to the disk before the password.
- **Protection if you want it**: opening with a fingerprint, another name and icon in the phone menu, a duress password that opens an empty app instead of yours and erases the messages, contacts and identity of that profile for good: the 24 words bring back only the identity. The phone turns on MTE memory checks by itself if it can.
- **Several profiles** — "Switch the profile" in the settings: accounts with a password, a fingerprint and an identity of their own. One is open at a time, the others receive nothing meanwhile. The entry screen offers no choice.
- **A profile can be erased at once:** "Delete the account" in the settings, or "Forgot the password?" on the entry screen. The second one can also keep the old database, in case the password comes to mind.
- **Disguised bridges** (obfs4, webtunnel, snowflake) are handled by the `lyrebird` program of the Tor Project, and the built-in bridges need it too. A separate command builds it. A build without it says that it does not understand such bridges.

It needs Android 10 or newer. On Android 10–12 the Wi‑Fi groups need the location permission and location switched on, and they work only while the app is on the screen. On Android 10 and 11 the app looks for Bluetooth neighbours only while it is open.
