# Panduan Build APK & Deployment Backend

## 1. Menjalankan Backend Relay (Docker / VPS)

1. Masuk ke folder `NEXUS-REMOTE/deployment`.
2. Siapkan variabel lingkungan:
   - `POSTGRES_PASSWORD`: password PostgreSQL yang kuat.
   - `NEXUS_ADMIN_PASSCODE`: passcode admin Controller.
3. Jalankan `docker compose up -d --build`.
4. Pasang Nginx (`nginx.wss.conf`) dengan sertifikat TLS Let's Encrypt agar koneksi WebSocket berjalan di atas `wss://` dan REST API di `https://`.

## 2. Build APK Debug & Release (Android Controller & Android Agent)

Pastikan Anda mengupdate `NEXUS_BASE_URL` di `app/build.gradle.kts` pada masing-masing modul (`android-controller` dan `android-agent`) agar mengarah ke URL HTTPS server Anda.

### Build Debug APK
```bash
cd NEXUS-REMOTE/android-controller
./gradlew assembleDebug

cd ../android-agent
./gradlew assembleDebug
```
Hasil APK Debug: `app/build/outputs/apk/debug/app-debug.apk`.

### Build Release APK (Signed)
Set environment variables keystore sebelum build:
```bash
export NEXUS_KEYSTORE_PATH=/path/to/nexus-release.jks
export NEXUS_KEYSTORE_PASSWORD=your_store_password
export NEXUS_KEY_ALIAS=nexus
export NEXUS_KEY_PASSWORD=your_key_password

./gradlew assembleRelease
```
Hasil APK Release: `app/build/outputs/apk/release/app-release.apk`.
