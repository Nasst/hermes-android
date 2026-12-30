# Hermes for Android

An unofficial native Android client (Kotlin and Jetpack Compose) for talking to your own self-hosted [Hermes Agent](https://github.com/NousResearch/hermes-agent). It connects straight to your gateway, with no server in between.

This project is not affiliated with or endorsed by Nous Research.

## A personal app

This app is 100% idiosyncratic: I made it for my own use, around how I like to work. You are welcome to use it for whatever you want, but I don't plan to actively develop it for others, and it may change at any time without notice.

**Status:** early. Tested on an emulator against Hermes 1.1.1. The code comments and names are in Spanish.

## Install

Open [nasst.github.io/hermes-android](https://nasst.github.io/hermes-android/) and scan the QR code with F-Droid. You will get updates from there. The APKs are also in [Releases](https://github.com/Nasst/hermes-android/releases).

## Features

- Live answers, with the agent's work folded away or shown step by step.
- Several chats, search, archive, and a separate launcher icon that opens a new chat with the keyboard ready.
- Voice messages and dictation, transcribed by your Hermes.
- Photos, files, and sharing from other apps.
- Approval cards showing the full request. You can approve, reject, or reply with what to change.
- Notifications for approvals and answers, optionally with the app closed.
- Your own buttons for frequent requests, stored on your Hermes.
- Dark theme by default.
- English and Spanish, following the phone's language. To add another one, translate `app/src/main/res/values/strings.xml`.

## Requirements

- Android 14 or newer.
- A Hermes with its web app enabled and username/password login.
- A private way to reach it, such as Tailscale.

**Security:** the app allows plain HTTP, because it is meant to run inside a VPN that already encrypts traffic. Do not use it with a public address without HTTPS.

## Build

You need a JDK (built with 25) and the Android SDK.

- `./compilar.sh` builds the app and runs the tests.
- `./compilar.sh :app:installDebug` installs it on the connected device or emulator.
- `./compilar.sh :app:assembleRapida` builds the optimized version, signed with the debug key.

For a release build (`:app:assembleRelease`), pass your signing key through environment variables: `HERMES_CLAVE_ARCHIVO` (keystore path), `HERMES_CLAVE` (password) and, if the alias is not `hermes`, `HERMES_CLAVE_ALIAS`.

## Publish a version

1. Change `versionApp` in `app/build.gradle.kts` and commit.
2. Push a tag with the same number, such as `v0.1.1`.

GitHub Actions tests, builds and signs the app, then updates the F-Droid repo on GitHub Pages (`publicar/`). The signing keys are secrets of the `publicar` environment. `publicar/crear-claves.sh` creates them once and uploads them; keep a backup, because the installed app cannot be updated without them.

## Test server

`servidor-de-prueba/` runs a real Hermes with a fake model. Its actions are simulated: nothing is sent or changed.

```bash
cd servidor-de-prueba
docker compose up -d
```

The first time, set the password for the `prueba` user to the one in `sonda.py`, then restart:

```bash
printf %s 'THE_PASSWORD' | docker compose exec -T hermes hermes webapp password --username prueba --password-stdin
docker compose restart hermes
```

From the emulator, the address is `http://10.0.2.2:9120`. The port is only open on your own machine.

The fake model reacts to words in your message, such as "mail" (asks for approval), "largo" (long answer) and "demora" (waits a few seconds). See `modelo.py` for the full list.

## Code map

In `app/src/main/java/ar/casa/hermes/`:

| File | What it does |
|---|---|
| `Modelo.kt` | What a chat is and how each event changes it. No Android code; covered by tests |
| `Red.kt` | HTTP, cookies and WebSocket |
| `App.kt` | App state and everything the app does |
| `Avisos.kt` | Notifications and the background connection |
| `Chat.kt`, `Pantallas.kt`, `Markdown.kt`, `Tema.kt` | The interface |
| `Grabadora.kt` | Voice recording |

## Design decisions

- **You can only approve with the full request on screen.** Android shortens notifications, so from there you can reject or open the card, but not approve.
- **Buttons live on the server**, in `app/botones.json` inside the Hermes data folder.
- **Background notifications** use a direct connection to your Hermes, with no third-party push service.
- **Photos are sent as file attachments.** Hermes cannot open images sent the other way when its terminal runs over SSH.

## Olimpo module

This repository also contains **Olimpo** (`:comun`, `:olimpo` and `:escritorio`; `ar.casa.olimpo`), a separate native app for the Olimpo agent system, for Android and Windows. It has its own id, icon, version, theme and F-Droid metadata, and a development variant (`ar.casa.olimpo.dev`, "Olimpo dev") that can be installed alongside the stable app. See [`olimpo/README.md`](olimpo/README.md). Hermes (`:app`) is unchanged and keeps its own releases and tags.

## License

Copyright (C) 2026 Nasst

[GPL-3.0-or-later](LICENSE). You can use, change and share this app, as long as you share your version under the same terms.

The Figtree font is under the [SIL Open Font License](licencias/figtree-OFL.txt). The icon was made with an AI image generator and then vectorized. Much of the code was written with Claude Code.
