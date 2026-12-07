# Gaspass

**Gaspass** — aplikasi Android untuk *Bypass all link* (SafelinkU, Sub4Unlock, Linkvertise, Bit.ly, TinyURL, ShrinkMe, MBoost, Ouo, dan layanan lain yang didukung).

Owner: **Mujotz** · Package: `com.jelan.gaspass`

Logika bypass di-port dari *Skip Link Bypass Scraper* (XvnSynC) dan memakai layanan https://sannxyz.my.id/.
Aplikasi ini bergantung pada layanan tersebut; kalau layanannya mati atau berubah, bypass ikut gagal.

## Fitur
- Tempel / ketik URL lalu tekan **Bypass**
- Terima link langsung dari menu **Bagikan** aplikasi lain
- Salin, buka, atau bagikan link tujuan

## Build di GitHub
1. Buat repo baru di akun **Mujotz**, lalu upload seluruh isi folder ini (termasuk folder `.github`).
2. Buka tab **Actions** → workflow **Build Gaspass APK** berjalan otomatis saat push (atau klik *Run workflow*).
3. Setelah hijau, unduh APK dari **Artifacts → Gaspass-APK** (`Gaspass-debug.apk` / `Gaspass-release.apk`).
4. Opsional: push tag `v1.0.0` untuk otomatis membuat GitHub Release berisi APK.

Workflow memakai Gradle 8.7 langsung dari Actions, jadi tidak perlu `gradle-wrapper.jar`.

## Build lokal
Butuh JDK 17 + Android SDK 34 + Gradle 8.7:
```
gradle assembleDebug
```
APK ada di `app/build/outputs/apk/debug/`.
