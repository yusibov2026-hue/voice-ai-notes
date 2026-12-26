# Voice AI — Native Android Voice Recorder & AI Notes

A lightweight, 100% native Android voice recorder with AI speech transcription (**Groq Whisper**) and structured note generation (**Google Gemini**), crafted with a **Modern Minimalist / Clean Soft Flat 2.0 + Card-Based UI**.

Built purely with **Kotlin + Android Framework SDK** — zero WebView, zero heavy UI frameworks, fast startup, and minimal APK footprint.

## Features

- **Native Audio Studio**
  - High-quality AAC (`.m4a`) microphone recording with live scrolling amplitude waveform
  - Pause, resume, cancel, and save controls
  - Import existing audio files (`.m4a`, `.mp3`, `.wav`, `.ogg`, `.webm`, `.flac`)
  - Interactive waveform audio player with tap/drag seeking and variable playback speed (`1x`, `1.25x`, `1.5x`, `2x`)
- **AI Transcription & Structured Notes**
  - **Groq Whisper (`whisper-large-v3-turbo`)** for ultra-fast speech-to-text
  - **Google Gemini (`gemini-helium` default, `gemini-3.5-flash-lite`, `gemini-3.8-flash`, `gemini-4-neon`, `gemini-4-carbon` + live API model fetch & custom model ID)** for structured summaries (executive summary, key takeaways, interactive action items checklist) or direct audio transcription
  - **SubLyter Voice AI Pipeline**: Groq Whisper `verbose_json` with hallucination filtering, uncovered-word recovery, WAV peak normalization, exponential retry/backoff, and automatic **Groq ↔ Gemini** fallback
  - Automatic fallback to Groq Llama if only a Groq API key is configured
  - 5 summary styles: **Balanced**, **Brief**, **Detailed**, **Study / Lecture**, and **Meeting Notes**
  - Regenerate summaries in any style, edit titles/transcripts, copy or share as Markdown
- **Modern Minimalist Card-Based Design**
  - Rounded gradient hero header, crisp elevated cards, subtle hairline dividers, warm amber AI badges
  - **Light**, **Dark**, and **System** themes (plus instant header toggle)
  - **6 Accent Color Palettes**: Olive (default `#658425 → #465E16`), Sage, Indigo, Terracotta, Plum, and Amber
  - **In-App Language Switcher**: **Auto** (matches device language), **English**, and **Russian**
- **History & Organization**
  - Full-text search across titles, summaries, transcripts, key points, and tasks
  - Category filters (`All`, `Meetings`, `Ideas`, `Lectures`, `Tasks`, `General`, `Favorites`)
  - Local-only storage for recordings and API keys

## Getting Started

1. Download the latest APK from [Releases](../../releases) and install it on Android 7.0+ (`minSdk 24`).
2. Open the **Settings** tab and enter your **Groq API key** (`gsk_...`) and/or **Google Gemini API key** (`AIza...`).
3. Tap **Test Key** to verify connectivity, choose your preferred theme, accent color, and language (**Auto / English / Russian**), then tap **Save Settings**.
4. Record a voice note or import an audio file to automatically transcribe and generate structured notes.

## Tech Stack

- **Language:** Kotlin 2.0.21 (JVM 17)
- **Android Gradle Plugin:** 8.7.2 (`compileSdk 36`, `targetSdk 36`, `minSdk 24`)
- **Architecture:** Zero external dependencies — native `MediaRecorder`, `MediaPlayer`, `HttpURLConnection`, custom `WaveformView`, and local JSON persistence (`filesDir`).

## Building from Source

```bash
./gradlew assembleDebug
```

The APK will be generated at `app/build/outputs/apk/debug/app-debug.apk`.
