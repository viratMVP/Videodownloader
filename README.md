# Video Downloader (Android)

Link paste karo ya kisi app se "Share" karo, video phone ke `Downloads/VideoDL` folder mein save ho jati hai.
Andar yt-dlp + ffmpeg chalta hai (youtubedl-android library), isliye 1000+ sites support hoti hain.

## GitHub se APK banane ke steps
1. GitHub par naya repo banao (e.g. `VideoDownloader`).
2. Is zip ke andar ki saari files repo mein upload/push karo (`.github` folder bhi, woh hidden hota hai).
3. Repo ke **Actions** tab mein "Build APK" workflow khud chalega (ya **Run workflow** dabao).
4. 5-10 minute baad workflow ke andar **Artifacts** mein `VideoDownloader-debug-apk` milega. Download karke unzip karo.
5. Phone mein `app-debug.apk` install karo (Settings mein "Install unknown apps" allow karna padega).

## Agar build fail ho
Actions mein fail hue step ka log copy karke bhej do, jo line fail hui hai wahi fix hogi.

## Notes
- Download ke waqt app khula rakho (background service nahi hai).
- Download fail hone par "Update yt-dlp" dabao. Sites badalti rehti hain.
- Local build chahiye toh Android Studio mein folder kholo, woh Gradle wrapper khud bana lega.
