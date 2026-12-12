# PeerChat protocol (draft, with encrypted chat since app version 0.7.0)

Every PeerChat device (PC, laptop, later Android) must follow exactly this. The reference code is in
`src/main/java/peerchat/net`. This file grows with every step; commands marked "planned" do not exist yet.

**A note on the names inside the keys.** The app was called HomeHub until version 0.7.0. The three labels that go into
the key derivation, `"HomeHub-pair-v1"`, `"HomeHub-auth-key-v1"` and `"HomeHub-enc-key-v1"`, keep that name on purpose.
Changing them would change every derived key and break existing pairings. Other implementations must use them exactly
as written.

## Transport

- TCP, default port **8888**. Every device listens on its own port and sends to the port of the other device.
- **One request per connection.** The caller connects, sends one line, reads one line, and closes.
- Text is UTF-8. A message is one line, ended by `\n`. A `\r` before the `\n` is tolerated and ignored.
- A line is at most **65 536 bytes** (without the line break). Longer lines are answered with `ERROR BAD_REQUEST` and the connection is closed.

## Line format

```
COMMAND arg1 arg2 arg3
```

- `COMMAND`: capital letters, digits and `_`, starting with a letter, at most 32 characters.
- Arguments are separated by **single spaces**. Every argument is **percent-encoded**, so it can never contain a space or a line break.
- An empty argument is an empty string between two spaces (`CHAT id  text` has an empty second argument).

### Percent-encoding

Encode the argument as UTF-8 bytes. Letters `A-Z a-z`, digits `0-9` and the characters `- . _ ~` stay as they are.
Every other byte becomes `%` followed by two **upper-case** hex digits.

- A space is `%20`, never `+`.
- A `+` is just a `+` when decoding (it does not mean space).
- When decoding, a broken `%` escape or text that is not valid UTF-8 makes the whole message invalid (`ERROR BAD_REQUEST`).

Examples: `My PC` becomes `My%20PC`, `100%` becomes `100%25`, `ä` becomes `%C3%A4`.

## Timeouts (recommended)

| What                         | Value  |
|------------------------------|--------|
| Connect                      | 2 s    |
| Waiting for the reply        | 5 s    |
| Connect while scanning       | 0.4 s  |
| Waiting for reply, scanning  | 1.5 s  |

A listener drops connections that do not send a full line within 5 seconds, and allows at most 64 connections at once.

## Device IDs

Every device has a permanent random ID in the form of a UUID (`95f27195-18cf-4b0c-8800-0ca07541c823`), created once at the first start and stored on that device. IDs are compared in lower case. Names are only for display and can change.

## Compatibility between versions

These rules hold for every app version 1.x. Version 0.7.0 already follows them.

1. **`protocolVersion` stays `1`.** Nothing checks the number today. It would only change for a break that older devices
   cannot cope with (a 2.0); the rules for that will be written when it happens.
2. **Only add, never change.** A command that exists keeps its fields, their order, their meaning and its reply. New
   features get new commands. The one exception is `HELLO`: it is not signed and only informational, so a later
   version may add fields at its end. Every device reads the first four fields and ignores the rest.
3. **An unknown command means "needs an update".** A device that does not know a command answers
   `ERROR UNKNOWN_COMMAND <command>`. When a sender gets that answer for a command that is part of this protocol, it
   tells the user that the other device needs a newer PeerChat, instead of showing a general failure. `HELLO` carries
   no list of features: a device finds out whether another one understands something by trying it. (The local
   commands `LOCAL_PING` and `LOCAL_SHOW` also answer `UNKNOWN_COMMAND`, to everybody who is not on this computer, on
   purpose. That answer says nothing about versions.)
4. **Devices older than 0.7.0** (still called HomeHub) cannot be taught this rule, so what they show when a newer
   device refuses their plain `CHAT` is up to them.

Frames from 0.7.0 that every 1.x device must keep understanding (they are checked by a test):

```
<- HELLO 95f27195-18cf-4b0c-8800-0ca07541c823 Laptop LINUX 1
<- HELLO 95f27195-18cf-4b0c-8800-0ca07541c823 Laptop LINUX 1 1.0.0     (a field at the end: ignored)
<- ERROR UNKNOWN_COMMAND CHATE
```

## Commands

### WHOAMI

Asks a device who it is. No arguments. Used by the network scan and when pairing.

```
-> WHOAMI
<- HELLO <deviceId> <name> <os> <protocolVersion>
```

| Field            | Meaning                                                              |
|------------------|----------------------------------------------------------------------|
| `deviceId`       | the device's UUID                                                    |
| `name`           | display name, for example the computer name                          |
| `os`             | `WINDOWS`, `LINUX`, `MACOS`, `ANDROID` or `UNKNOWN`                  |
| `protocolVersion`| `1` (stays `1` for all 1.x versions, see Compatibility between versions) |

The receiver of a HELLO must treat everything in it as untrusted: remove control characters from the name, cut it to 64 characters, and ignore a HELLO whose ID is not a valid UUID.

### ERROR

Any request can be answered with an error instead of its normal reply.

```
<- ERROR <code> <message>
```

| Code              | Meaning                                                                 |
|-------------------|-------------------------------------------------------------------------|
| `BAD_REQUEST`     | The line was malformed, too long, or arguments were missing or invalid. |
| `UNKNOWN_COMMAND` | The command does not exist here. The message is the command name. For a command that newer devices send, it means this device needs an update. |
| `BUSY`            | Too many connections right now (in total, or from your address: more than 16 open at once or more than 100 new ones in 10 seconds). Try again later. |
| `NOT_PAIRED`      | The sender is not paired here, or its signature is wrong (both look the same on purpose). |
| `INTERNAL`        | The device had an internal problem.                                     |

## Network scan

A device finds others by sending `WHOAMI` to every address `a.b.c.1` to `a.b.c.254` of its own `/24` network (except its own address) on the default port, all at the same time. Everything that answers with a valid `HELLO` is a PeerChat device. The device ID, not the address, identifies a device: a device that answers on several addresses is listed once, and a device with the scanner's own ID is skipped.

## Pairing

Two devices must pair before they may exchange messages. One device is the **requester** (A), the other the
**responder** (B). The responder shows a 6-digit code on its screen; the user types it on the requester.
**The code is never sent over the network.** Both devices work it out themselves from a key exchange, and the
requester compares what the user typed with its own result. If someone is in the middle, the two devices get
different codes and the pairing fails.

### Steps

```
1.  A -> B   PAIR_REQ <idA> <nameA> <osA> <keyA> <portA>
    B -> A   PAIR_WAIT <idB> <nameB> <osB> <keyB>        (B now shows the code to its user)
             or  ERROR BUSY ...  /  ERROR BAD_REQUEST ...
2.  The user types the code on A. A compares it with its own result. Nothing is sent. Three wrong tries end it.
3.  A -> B   PAIR_CONFIRM <idA> <proofA>
    B -> A   PAIR_OK <proofB>                            (both devices now save each other)
             or  PAIR_DENIED <reason>
    A -> B   PAIR_CANCEL <idA>      (any time before step 3, if the user gives up)
    B -> A   PAIR_CANCELLED
```

- `key*` is an ephemeral EC public key, see below. `id*`, `name*`, `os*` are as in HELLO.
- `portA` is the TCP port A listens on, as plain decimal digits (1 to 65535, no sign, no leading zeros). B needs it to
  reach A later; it cannot be read from the connection because A connects from a random port.
- `PAIR_DENIED` reasons: `NO_SESSION` (rejected, expired, cancelled or unknown), `BAD_PROOF`, `LOCKED`.
- A saves B only after `PAIR_OK` carries a correct `proofB`. B saves A when it accepts `proofA`. Each side saves
  the other's ID, name, OS, last address, listening port and the 32-byte pairing key. A re-pairing replaces the old entry.
- The requester should check that `idB` is the device it meant to reach (for example the one it found by scanning)
  and send `PAIR_CANCEL` if not. A device must refuse (`ERROR BAD_REQUEST`) a PAIR_REQ carrying its own ID.

### Responder rules

- Only **one** request waits for its code at a time. Another device asking meanwhile gets `ERROR BUSY`.
  The same requester ID starting over replaces its earlier request.
- A request is valid for **2 minutes**.
- Three wrong proofs cancel the request (`PAIR_DENIED LOCKED`).
- The responder takes the requester's address from the connection, not from anything the requester says.

### Keys

- Curve **P-256** (secp256r1), a new key pair for every pairing request, both sides.
- A public key is sent as the **X.509 SubjectPublicKeyInfo DER bytes, base64url without padding**
  (`Base64.getUrlEncoder().withoutPadding()`), about 122 characters. This text is used unchanged everywhere below.
- A received key must be a valid P-256 point: refuse anything else with `ERROR BAD_REQUEST`.
- `secret` = ECDH(own private key, other's public key), the 32-byte x coordinate (Java's `KeyAgreement "ECDH"`).

### Deriving code, key and proofs

All HMACs are HMAC-SHA256. Everything below is computed identically on both devices.

1. **transcript** = six fields in this order, each as a 2-byte big-endian length followed by its UTF-8 bytes:
   `"HomeHub-pair-v1"`, `idA`, `idB`, `keyA` (as text), `keyB` (as text), `portA` (as decimal text).
   IDs are lower case. The port is in the transcript so that nobody can change it on the way without breaking the pairing.
2. **pairing key** (32 bytes) = HMAC(key = `secret`, data = `"key"` + transcript).
3. **code** = HMAC(key = `secret`, data = `"code"` + transcript); take the first 4 bytes as an unsigned
   big-endian number, modulo 1 000 000, written with leading zeros to 6 digits.
4. **proof(label)** = base64url without padding of
   HMAC(key = pairing key, data = UTF-8 of `label|code|idA|idB`).
   `proofA` uses label `confirm`, `proofB` uses label `accepted`.

Compare proofs without stopping at the first difference. The code typed by the user may contain spaces or dashes
(ignore them). The requester allows **3** wrong typed codes, then gives up and sends `PAIR_CANCEL`.

### Test vector

Use it to check your implementation of steps 1 to 4. `secret` = bytes `00 01 02 ... 1f`,
`idA` = `aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa`, `idB` = `bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb`,
`keyA` = `KEY-A`, `keyB` = `KEY-B` (plain text here, only to test the derivation), `portA` = `8888`.

```
transcript   000f486f6d654875622d706169722d7631002461616161616161612d616161612d616161612d616161612d616161616161616161616161002
             462626262626262622d626262622d626262622d626262622d62626262626262626262626200054b45592d4100054b45592d42000438383838     (one line, no break)
pairing key  327c09cbb3f3104d3d3d4fed6d860371d3e5f2b74e313dfaa8caed4e7491564e
code         156794
proofA       kRe1wP2Pi8ZjO4YwTVPCOsYT_FVX7yWFwuzPYKtWucI      (label "confirm")
proofB       BguERe3uAxjnQy_XNsY7DM0h7rVwGtrJqY61I9mcG_g      (label "accepted")
```

## Signed commands

After pairing, every command that must come from a paired device carries a **signature** as its last argument.
Only a device that holds the pairing key can make it, so a receiver can trust who sent the command, and nobody can
change a message on the way without the signature breaking.

- **authKey** = HMAC-SHA256(key = pairing key, data = `"HomeHub-auth-key-v1"`).
- **signature** = base64url without padding of HMAC-SHA256(key = authKey, data = D), where D is the command name and
  then every argument except the signature, each as a **4-byte big-endian length** followed by UTF-8 bytes.
- The receiver looks the sender up by its ID, recomputes the signature from the arguments it received, and compares
  without stopping at the first difference. An unknown sender and a wrong signature get the **same** answer:
  `ERROR NOT_PAIRED Not paired`. Nothing from such a command is stored, shown or acted on.
- Re-pairing creates a new key, so everything signed with the old key stops working at once.

Test vector (pairing key = the `pairing key` above, as bytes):

```
UNPAIR   fields: idA                                          -> -ZlxvWOZ_PYGEyLEGsZNIDENWImfBfOZ1_w_LRvur6k
example  command "CHAT" (only a name for this check; no such command exists any more), fields: 11111111-2222-3333-4444-555555555555, idA, DIRECT, "Hello, wörld! 😀"
                                                              -> oGBvuryRVmB6TTp6GvoGBBI3g9-FBUa2tQc1_HGoAns
```

### CHATE (encrypted chat message)

```
-> CHATE <msgId> <senderId> <scope> <nonce> <ciphertext> <signature>
<- CHAT_ACK <msgId>
```

The text of a message is **encrypted**, so somebody listening on the network sees only random-looking data. (Until app
version 0.6 the command was the plain `CHAT`; it no longer exists. A device that receives `CHAT` answers
`ERROR UNKNOWN_COMMAND`, and a device that does not know `CHATE` does the same. The sender then tells its user that
the other device needs an update. Devices from 0.7.0 on can chat with each other.)

| Field        | Meaning                                                                                          |
|--------------|--------------------------------------------------------------------------------------------------|
| `msgId`      | a new random UUID (lower case) for every message; it is the same on both devices                 |
| `senderId`   | the sender's device ID                                                                           |
| `scope`      | `DIRECT` (to this device only) or `EVERYONE` (the sender sent it to all its paired devices)      |
| `nonce`      | 12 random bytes, base64url without padding (16 characters), new for every CHATE that is sent     |
| `ciphertext` | the encrypted text followed by the 16 byte tag, base64url without padding                        |

**Encryption** is AES-256-GCM:

- **encKey** = HMAC-SHA256(key = pairing key, data = `"HomeHub-enc-key-v1"`). This is a different key from the
  **authKey** used for signatures.
- **plaintext** = the message text in UTF-8, at most 4000 characters (an emoji counts as one).
- **associated data** (checked but not encrypted) = the command name `CHATE`, `msgId`, `senderId` and `scope`, each as a
  **4-byte big-endian length** followed by UTF-8 bytes (the same encoding as for signatures). A ciphertext therefore
  cannot be moved into another message, another chat or another sender.
- The nonce must be random and must never be used twice with the same key. A repeated send of the same message
  (a retry) uses a **new** nonce and so produces a different ciphertext; the `msgId` stays the same.
- base64url uses `A-Z a-z 0-9 - _`, so nothing in these two fields needs percent-encoding.

**Signature** (see Signed commands): the signed fields are `msgId`, `senderId`, `scope`, `nonce`, `ciphertext`, in this
order, exactly as they appear on the wire. The signature is encrypt-then-sign: **check the signature first**, and only
then decrypt.

Receiver rules:

- Unknown sender or wrong signature: `ERROR NOT_PAIRED` (the same answer for both). Nothing is decrypted or stored.
- Signature fine but the data cannot be decrypted (bad base64url, wrong nonce length, failed tag check, text that is not
  valid UTF-8): `ERROR BAD_REQUEST`.
- After decrypting, the text must not contain control characters other than line break and tab, and must not be empty
  after trimming. The receiver removes control characters and trims before saving.
- A broadcast is sent as **one CHATE per paired device**, each encrypted and signed with that pair's keys, with scope
  `EVERYONE`.
- **Idempotent:** if the receiver already has `msgId`, it answers `CHAT_ACK` again and shows nothing new. A sender may
  therefore repeat a message whenever it is unsure whether it arrived.
- The receiver saves it, in the chat `EVERYONE` for scope `EVERYONE`, otherwise in the chat with the sender (named by
  the sender's device ID), with its own arrival time. The sender's clock is not used.
- Answers: `CHAT_ACK <msgId>`, `ERROR BAD_REQUEST`, `ERROR NOT_PAIRED`.

Test vector (pairing key = the `pairing key` above; nonce = bytes `00 01 02 ... 0b`):

```
msgId       11111111-2222-3333-4444-555555555555
senderId    aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa
scope       DIRECT
text        "Hello, wörld! 😀"
encKey      489f54511faf5270817f022b0e4cbcbd25e1f92d8e39f2d4c2fc048959b5ccf0
aad (hex)   0000000543484154450000002431313131313131312d323232322d333333332d343434342d3535353535353535353535350
            000002461616161616161612d616161612d616161612d616161612d61616161616161616161616100000006444952454354     (one line, no break)
nonce       AAECAwQFBgcICQoL
ciphertext  D61W8A4d4msFHr9al3W2K5K9taszWLNoxNpTnpNnGAMvfWU
signature   02-jWM5HblAwUSv7cGUJLFzmqKkzJ--_997ajG9T6Q4      (over msgId, senderId, scope, nonce, ciphertext)
```

Sender side: save the message first, then send. A message is **delivered** only after `CHAT_ACK` came back with the
same `msgId`. A broadcast is delivered when every paired device acknowledged, partly delivered when only some did, and
failed when none did. Everything else (no connection, timeout, `NOT_PAIRED`, any other reply) means not delivered.
A device whose address has changed is found again with the signed `LOCATE` (below).

`PRESENCE`, `PRESENCE_QUERY` and `LOCATE` carry no secrets and are signed only, not encrypted. Stored messages are kept
as plain text in each device's own database (protected by the file permissions of the data folder).

### UNPAIR

```
-> UNPAIR <senderId> <signature>
<- UNPAIR_OK
```

Tells a paired device that this device removed the pairing. The signed field is `senderId`. The receiver removes the
pairing (the saved chats stay). A device removes the pairing locally first and tells the other one on a best-effort
basis: if the other device is switched off, it keeps the pairing until it is told or removed by hand, and its messages
to the removed device are answered with `NOT_PAIRED`.

### PRESENCE

```
-> PRESENCE <senderId> <state> <seq> <signature>
<- PRESENCE_OK
```

Tells a paired device whether this device is online. `state` is `ONLINE` or `OFFLINE`. `seq` is a number that grows
with every message of this sender (decimal digits); the sender uses its clock in milliseconds, but never less than the
last number it used plus one. The signed fields are `senderId`, `state`, `seq`, in this order.

- A device is **online** while PeerChat is running, its window is not minimized and Ghost Mode is off. Otherwise it
  reports `OFFLINE`. Ghost Mode (switched on by the user) makes a device report `OFFLINE` always, whatever the window
  does; it still receives everything.
- A device sends its state to every paired device when it changes (after waiting about 1 second, so that a quick
  minimize and restore sends nothing), when it starts, right after pairing, and **every 30 seconds** while it is online.
  When it quits it sends `OFFLINE`.
- A receiver counts a device as offline when it has not heard from it for **90 seconds**. That covers crashes and
  switched-off devices.
- **Replay protection:** the receiver remembers the highest `seq` it accepted from each device and ignores a message
  with a lower or equal number (it still answers `PRESENCE_OK`). The exception: if nothing was accepted from that
  device for longer than the 90 seconds, any validly signed message is accepted, so a device whose clock was set back
  does not stay offline.
- Answers: `PRESENCE_OK`, `ERROR BAD_REQUEST` (malformed: missing fields, bad ID, bad state, `seq` not a number),
  `ERROR NOT_PAIRED`.
- Presence is only for display. It must never decide whether a message is sent: a device in Ghost Mode still receives
  chat messages.

### PRESENCE_QUERY

```
-> PRESENCE_QUERY <senderId> <signature>
<- PRESENCE <deviceId> <state> <seq> <signature>
```

Asks a paired device for its state, which a device does when it starts. The signed field of the question is
`senderId`. The answer is an ordinary signed `PRESENCE` of the answering device (signed with the key of that pair), and
the asker handles it like any other `PRESENCE`. A device in Ghost Mode answers `OFFLINE`. Unknown senders and wrong
signatures get `ERROR NOT_PAIRED`.

### LOCATE

```
-> LOCATE <senderId> <nonce> <signature>
<- LOCATE_OK <deviceId> <name> <os> <protocolVersion> <signature>
```

Used to find a paired device again after its address has changed (the router hands out new ones). The asker sends
`LOCATE` to every address of the home network on the port of that device; only that device can answer, and nobody
else learns anything. `nonce` is a fresh random text for each question (1 to 64 characters, for example base64url of
16 random bytes). The signed fields of the question are `senderId`, `nonce`. The signed fields of the answer are
`deviceId`, `nonce`, `name`, `os`, `protocolVersion` (the nonce is taken from the question and is not repeated in the
answer). The asker checks the signature with the key of the device it is looking for, so an old answer cannot be
replayed and an impostor cannot answer.

A device answers `LOCATE` **also in Ghost Mode**. That is why a hidden device can still be found by the devices it is
paired with. Unknown senders and wrong signatures get `ERROR NOT_PAIRED`.

**Ghost Mode and `WHOAMI`:** while Ghost Mode is on, a device does not answer `WHOAMI` at all (it closes the connection
without a reply), so it does not appear in anybody's network scan. Pairing by typing an address still works: the
other user has to confirm the code on the screen.

Test vectors (pairing key as above; `idA`, `idB` as in the pairing vector):

```
PRESENCE        fields: idA, ONLINE, 1700000000000     -> RZpSWXNdA0NVrC5bTR2tmWmqQuL94n_BkS-r509MSa4
PRESENCE_QUERY  fields: idB                            -> ps_rhjkg5MHPNxz1wuQbqAM9kFBwHIqmOLH5Y9rvfiM
LOCATE          fields: idB, bm9uY2UtMTIzNDU2Nzg       -> -8vfMm1yeKgGk5v4IiuoyocioW0BeJFAI1qhX0ybRWY
LOCATE_OK       fields: idA, bm9uY2UtMTIzNDU2Nzg, Laptop, LINUX, 1
                                                       -> _otE61BS1jO28GEfu9MR5DSGtRhmCnjvw5NkhWT8jwU
```

## Local commands (this computer only)

Two commands are not part of the protocol between devices. They let a second PeerChat on the same computer find the
first one, so that starting PeerChat while it waits in the tray brings its window up instead of ending with "port in
use". They are answered only when the request comes from a loopback address; every other sender gets
`ERROR UNKNOWN_COMMAND`, exactly as for a command that does not exist.

```
LOCAL_PING      -> LOCAL_OK
LOCAL_SHOW      -> LOCAL_OK      (the window comes up; a PeerChat without a window answers ERROR UNKNOWN_COMMAND)
```

## Planned (not final, not implemented yet)

- Sending files over the home network

## Testing by hand

With netcat you can talk to a device directly:

```
printf 'WHOAMI\n' | nc 192.168.178.58 8888
```
