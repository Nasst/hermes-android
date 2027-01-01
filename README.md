# Olimpo apps

Native apps for Android and Windows (Kotlin and Compose Multiplatform) for talking to **Olimpo**, a self-hosted personal agent system. They connect straight to your own server, with nothing in between.

## Personal apps

These apps are 100% idiosyncratic: I made them for my own use, around how I like to work. You are welcome to use them for whatever you want, but I don't plan to actively develop them for others, and they may change at any time without notice. The Olimpo server is not public, so on their own they are mostly useful as an example.

**Status:** early. The code, its comments and most documents are in Spanish.

## Install

**Android 14 or newer:** open [nasst.github.io/olimpo-apps](https://nasst.github.io/olimpo-apps/) and scan the QR code with F-Droid. You will get updates from there.

**Windows:** run `escritorio/instalar.ps1`, which builds and installs it (needs a JDK 25). After that it updates itself: it looks for new versions in [Releases](https://github.com/Nasst/olimpo-apps/releases), checks their signature and asks before installing.

## Features

- Chat with your assistant, see its steps and stop an answer.
- Give tasks to Teseo, the agent that browses the web: watch its steps, stop it, and take its report to your assistant.
- Approval cards showing the full request; you can only approve with it on screen.
- Active permissions and the history of actions.
- Dictate messages: the words show up while you talk, and you can fix them before sending.
- Attach photos and files, also by sharing from another app, dragging or pasting; open, save or share what the assistant makes.
- Load the keys Olimpo needs without ever being able to read them back.
- Notifications with the app closed, with no third-party push service.
- English and Spanish.

## Layout

| Folder | What it is |
|---|---|
| `comun/` | What both apps share: logic, connection, screens and texts |
| `olimpo/` | The Android app. Its [README](olimpo/README.md) explains how to build, test and publish both |
| `escritorio/` | The Windows app |
| `publicar/` | Signing, F-Droid repo and web page |
| `app/` | [Hermes for Android](app/README.md), an earlier and separate app for Hermes Agent |

**Security:** the apps allow plain HTTP, because they are meant to run on the same machine or inside a VPN that already encrypts traffic. Do not use them with a public address without HTTPS.

## License

Copyright (C) 2026 Nasst

[GPL-3.0-or-later](LICENSE). You can use, change and share these apps, as long as you share your version under the same terms.

The Figtree font is under the [SIL Open Font License](licencias/figtree-OFL.txt). The icons were made with an AI image generator. Much of the code was written with Claude Code.
