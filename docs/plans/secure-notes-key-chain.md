# Plan: password changes that reach every secure note

Status: phases 1 and 2 released in v0.10.0; phase 3 (recovery key) built 2026-12-20; phase 4 planned. Written 2026-12-19, after v0.9.0.

## Problem

Changing the NextPad password (Settings > Change NextPad password) only switches the notes that are open.
Every other `.npsecret` file keeps the old password. After a restart the old password is forgotten, so an
old note (still on disk, restored from the Recycle Bin, a backup, git or a sync conflict) asks for a password
the user may no longer remember. NextPad can't find and rewrite every note, because notes live anywhere and
can be deleted, moved or restored from outside.

There is also a small bug: after a password change, an open **unlocked** note with unsaved changes (or no
file yet) keeps a session backup encrypted with the **old** password until the user types in it again.

## Goals

- **Simple:** no list of note locations, no folder scanning, no vault file. Notes stay separate plain files.
- **Robust:** works with notes that are deleted, moved or restored from outside. One small file to keep safe.
  Every note still opens with its own password on any computer, as today.
- **Secure:** no password is ever written down, not even encrypted. Nothing weaker than today.

## The idea: password generations and a key chain

Each NextPad password is a **generation** with a random id (e.g. `k7f3a9`, never a counter, so two computers
never collide). When the password changes, the previous generation's key is kept in a small **key chain**,
encrypted with the new password. An old note names its generation in clear text, so NextPad looks that
generation up in the key chain and opens the note with the current password. On the next save the note moves to
the current generation.

### Keys

- Per generation: a random salt and `W = PBKDF2-HMAC-SHA256(password, salt, 600 000)`, the **wrapping key**.
  All notes of one generation share that salt, so `W` is derived **once per session**, not once per note (faster
  unlocking). Sharing a salt among one user's notes costs nothing: they share the password anyway, and the salt
  is still random per generation, so precomputed tables don't help.
- Per note (unchanged): a random data key that encrypts the text; the note's password slot holds the data key
  wrapped with `W`.

### Note format (backward compatible, `version` stays 1)

The password slot gets one new field, `keyId`. Everything older NextPads read stays the same, and they ignore
unknown fields, so 0.7 to 0.9 still open new notes with the password.

```json
"keys": [ { "type": "password", "keyId": "k7f3a9", "kdf": "PBKDF2-HMAC-SHA256", "iterations": 600000,
            "salt": "...", "iv": "...", "key": "..." } ]
```

### Key chain file: `keychain.json` in the application data folder

It sits next to `settings.json` and `session.json` (`AppPaths.configDir()`) and replaces `password-check.json`:

- Windows: `%APPDATA%\NextPad\keychain.json` (Roaming: with a roaming profile it follows the user to other PCs)
- macOS: `~/Library/Application Support/NextPad/keychain.json`
- Linux: `~/.config/nextpad/keychain.json` (or under `$XDG_CONFIG_HOME`)
- Portable zip: next to the program, so it travels with the portable copy (e.g. on a USB stick)

That is only the **default**. *Settings > Secure notes > Key chain location* lets the user pick another folder,
e.g. a synced one (Dropbox, OneDrive) so several computers share one key chain. Rules that keep this robust:

- The chosen path is stored in `settings.json`; "Reset to default" moves the key chain back to the application data folder.
- Changing the location **moves** the file: it is copied, the copy is read back and verified, and only then is
  the old file removed. If a key chain already exists at the new place, NextPad asks which one to keep and never
  merges two silently.
- If the chosen folder is missing (e.g. an unplugged drive or a sync client not running), NextPad says so once and
  falls back to asking for passwords. It never creates a new, empty key chain there, because that would orphan the real one.
- Syncing is safe because the file is encrypted. If two computers change the password at the same time, the sync
  client may leave a conflict copy next to `keychain.json`. NextPad keeps using `keychain.json` and mentions the copy
  once; notes of the other generation ask for their password, as today. No automatic merge: it would need both
  passwords and isn't worth the complexity.

```json
{
  "format": "nextpad-keychain", "version": 1,
  "current": { "keyId": "k7f3a9", "kdf": "PBKDF2-HMAC-SHA256", "iterations": 600000, "salt": "...",
               "check": "<AES-GCM of a fixed text with W: tells whether a typed password is right>" },
  "previous": [
    { "keyId": "a1b2c3", "iv": "...", "key": "<that generation's W, wrapped with the current W>" }
  ]
}
```

- `previous` is a **flat list**, all wrapped with the current `W`, not a chain of links. A password change
  unwraps the list with the old `W` and wraps it again with the new one, so opening any old note is a single
  step and a damaged middle link can't cut off older generations.
- It stores **wrapping keys, never passwords**. An old password that is also used elsewhere is never written.
- AES-GCM with associated data (`nextpad-keychain/1/...`) binds each entry to its purpose.

### Flows

- **First password (protect a note):** create `keychain.json` with a new generation; the note's slot gets
  that `keyId` and salt.
- **Unlock:** typed password -> derive `W` with the current salt -> check -> keep `W` in memory for the
  session, as the password is kept today. Cleared on the same events that clear it today.
- **Open a note:** read its slot's `keyId`:
  - current generation: unwrap with the cached `W`, with no password prompt and no PBKDF2;
  - a previous generation: unwrap that generation's `W` from the key chain, then the note;
  - unknown or no `keyId` (notes from 0.7 to 0.9, or from another computer): as today, try this session's
    passwords, then the unlock screen asks. "This note may use an older password" stays.
- **Opened through an old generation:** the note's key switches to the current generation in memory, and it
  is written that way on the **next save**. NextPad doesn't rewrite a file just because it was viewed: that would
  surprise git and sync clients. No toast is needed; the status bar could show "Older password: updated on save".
- **Change password:** ask for the old password, then the new one -> new generation (new id, salt, `W`) ->
  `previous` = old list + old `W`, all wrapped with the new `W` -> write `keychain.json` atomically -> switch
  the open notes (as today) -> rewrite their session backups (the bug fix below).

### Robustness

- `keychain.json` is written to a temporary file, then renamed over the old one; the previous version is kept
  as `keychain.json.bak`. If the file is unreadable, NextPad says so and falls back to asking for passwords;
  it never deletes or recreates it silently.
- **Losing `keychain.json` costs only convenience:** every note still opens with the password it was saved
  with, as today.
- A crafted file can't hang NextPad: the existing iteration cap and size checks apply to the key chain too.
- **Migration from 0.9:** if `password-check.json` exists and `keychain.json` doesn't, the next successful
  password entry creates the key chain for that password (a new generation) and removes the old check file.
  Notes from 0.7 to 0.9 have no `keyId` and open as today; each moves to the generation on its next save.
  **Limitation:** a 0.7 to 0.9 note that is never saved by a newer NextPad before a password change still needs the
  password it was saved with: its salt is its own, so the key chain can't open it.

### Security notes

- Anyone with the current password can open every older generation's notes through the key chain. That is
  intended (it's the same person) and no weaker than today, where they could type the old password.
- **A leaked old password:** old copies of notes can still be opened with it, as with any encryption. For that
  case there is the manual "re-lock" tool (phase 4).
- By default the key chain lives on this computer, so another computer has its own chain and an old note there
  asks for its old password, as today. Users who want one chain everywhere point *Key chain location* at a
  synced folder (see above).

## Phases

1. **Bug fix (small, could be 0.9.1):** `SessionManager` rewrites a note's backup when its key changes, not
   only when its text changes: track the `SecureNote.Key` used for the backup, next to `backedUpContent`.
   Test: change the password with an unlocked, unsaved note open, restart, and unlock with the new password.
2. **Key chain:** `core/security/KeyChain` (create, check, change, unwrap a generation) plus the `keyId` slot
   and shared-salt wrapping in `SecureNote`; `SecureNotes` uses the cached `W` and the key chain; migration from
   `password-check.json`. Unit tests in core:
   - round trip of the key chain file;
   - two password changes, then opening notes of generation 1, 2 and 3 with the current password;
   - wrong password; tampered key chain or entry; unknown `keyId`;
   - 0.9 notes still open;
   - new notes keep every field older versions need (check the JSON).
3. **Recovery key (built):** 25 Crockford base32 characters (about 125 bits), shown once with Copy/Save; NextPad
   suggests it after the first protection. Its wrapping key `R = PBKDF2(key, salt, 100 000)` gives every note a
   second slot (`"type": "recovery"`, `keyId` = the recovery key's id; added on the next save, at once for open
   notes). The key chain stores `R` wrapped with `W` (so new notes get the slot) and `W` wrapped with `R`, so the
   recovery key unlocks the chain and a forgotten password can be reset with every generation kept. A new or removed
   key is listed in `retiredRecovery`; notes drop its slot on the next save, but keep recovery slots of other
   computers' keys. A recovery slot damaged by NextPad 0.7 to 0.9 (which rewrote unknown slots) is ignored and
   replaced.
4. **Optional "re-lock" tool**, for a leaked password: pick a folder; every note in it is rewritten to the
   current generation, and optionally the old generations are dropped from the key chain. Files are written
   atomically; files that changed since they were read are skipped and listed.

## Out of scope

- One vault file for all notes (loses per-customer files, sharing one note, and robustness against sync
  conflicts).
- A remembered list of note locations (privacy: file names say something), and automatic folder scanning.
- OS keychain integration ("remember on this device"): still the separate v2 item.
