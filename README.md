# ULTRON AI 2.0 - Full project (Kotlin + Jetpack Compose + Gemini)

IMPORTANT: Ye code maine likha hai lekin is environment me compile/test NAHI ho paya
(internet + Android SDK nahi tha). Pehli build me chhoti compile errors aa sakti hain -
error text copy karke Claude ko bhejo, fix mil jayega.

## Kya implemented hai
- Dashboard: animated AI core, sound-wave, mic, chat, history (Room), quick actions, Chat/Study mode, Web-search toggle
- Gemini (REST): API key (EncryptedSharedPreferences), connect/disconnect/test, model list, temperature/tokens, google_search grounding
- Voice: SpeechRecognizer (hi-IN/en-IN), TextToSpeech, voice picker, speed/pitch, interrupt (core tap), continuous mode
- Phone control: open apps, camera, settings, calculator, home, alarm/timer, reminders, YouTube search/play
  Accessibility: back, recents, scroll, tap-on-text (user ko khud ON karna padta hai; tap pehle confirm maangta hai)
- Offline commands (bina internet): open app, YouTube, calculator, time/date, alarm/timer, home/back/scroll, yaad rakho
- Coding mode: generate/debug/explain/format/terminal/Android project, copy, save snippets
- Tools: notes, reminders, calculator, weather (Open-Meteo), translator, image/camera/PDF AI, file manager (user-chosen folder)
- Floating bubble: draggable overlay, chat panel, mic, minimize
- Settings: 13 sections incl. theme, privacy, memory

## Limitations (honest)
- Wake word ("Hey Ultron") NAHI hai - Android background mic allow nahi karta.
- YouTube auto-play ke liye optional YouTube Data API key chahiye; bina key ke search results khulte hain.
- Android voices ka gender nahi batate; male voice aap Settings me chunte ho (pitch bhi kam rakho).
- Speech recognition ke liye phone me Google Speech Services chahiye.
- Reminders phone restart par dobara set karne padte hain.
- Client-side API key limitation: public app ke liye backend proxy chahiye.
- Smart-home / PC link / plugins: sirf architecture (brain/, ActionExecutor me naye action types add kar sakte ho), feature nahi.

## Termux build
1. pkg update && pkg upgrade
2. pkg install openjdk-17 gradle aapt2 unzip git
   (agar `gradle --version` 9.x dikhaye to Gradle 8.9 manually download karo - AGP 8.5.2 ko Gradle 8.7-8.x chahiye)
3. Android SDK (aarch64 ke liye): ~/android-sdk me ye hona chahiye:
   platforms/android-34/ aur build-tools/34.0.0/
   Termux ke liye ready SDK builds GitHub par milti hain (search: "Lzhiyong termux android sdk aarch64").
   export ANDROID_HOME=$HOME/android-sdk
4. unzip UltronAI-full.zip && cd ultron2 && ./build_termux.sh
5. APK: app/build/outputs/apk/debug/app-debug.apk
   termux-setup-storage; cp app/build/outputs/apk/debug/app-debug.apk ~/storage/downloads/
   File manager se install karo (Unknown sources allow).

## Troubleshooting
- "SDK location not found": ANDROID_HOME set karo / build_termux.sh dobara chalao
- aapt2 daemon error: `pkg install aapt2` aur script se hi build karo (-P override)
- OutOfMemory: gradle.properties me -Xmx kam/zyada karo, --no-daemon rakho, baaki apps band karo
- Kotlin/KSP version error: root build.gradle.kts me Kotlin 1.9.24 + KSP 1.9.24-1.0.20 pair rehna chahiye
- Mic kaam nahi: Settings > Apps > ULTRON > Permissions > Microphone; Google app update karo
- Bubble nahi dikhta: Settings > 8 me overlay permission do, phir switch ON
