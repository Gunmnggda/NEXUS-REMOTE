# Panduan Build APK & Deployment Backend (Termasuk STUN/TURN)

## 1. Menjalankan Backend Relay (Node.js / Wispbyte / Docker VPS)

1. Gunakan paket deploy Wispbyte atau folder `NEXUS-REMOTE/deployment`.
2. Siapkan variabel lingkungan (lihat `.env.example`):
   - `NEXUS_ADMIN_PASSCODE`: PIN 6-digit Admin Panel Web (default server jika tidak diset: PIN 6-digit admin yang dikonfigurasi operator).
   - `POSTGRES_PASSWORD`: password PostgreSQL (jika menjalankan backend Postgres di `NEXUS-REMOTE/backend`).
   - **STUN/TURN WebRTC (Opsional untuk jaringan seluler/NAT ketat)**:
     - `NEXUS_STUN_URLS`: daftar server STUN dipisah koma (default Google STUN sudah aktif).
     - `NEXUS_TURN_URLS`: misal `turn:turn.domainanda.com:3478,turns:turn.domainanda.com:5349`.
     - `NEXUS_TURN_SHARED_SECRET`: secret `use-auth-secret` coturn untuk kredensial TURN sementara HMAC-SHA1 (disarankan).
     - Atau `NEXUS_TURN_USERNAME` & `NEXUS_TURN_CREDENTIAL` jika menggunakan kredensial TURN statis.
     - Atau `NEXUS_ICE_SERVERS_JSON` untuk konfigurasi JSON `RTCIceServer[]` penuh.
3. Pastikan reverse proxy (Nginx / Cloudflare / Wispbyte) melayani **HTTPS** dan meneruskan upgrade **WSS** (`/ws`).

## 2. Build APK Debug & Release (`android-agent` -> tertanam di `android-controller`)

Alur CI GitHub Actions (`.github/workflows/android-build.yml`) membangun `android-agent` terlebih dahulu lalu menyalin `app-release.apk` menjadi asset `NEXUS-REMOTE/android-controller/app/src/main/assets/nexus-agent.apk` sebelum membuild `android-controller`.

### Build Lokal
```bash
cd NEXUS-REMOTE/android-agent
./gradlew assembleRelease

cp app/build/outputs/apk/release/app-release.apk \
   ../android-controller/app/src/main/assets/nexus-agent.apk

cd ../android-controller
./gradlew assembleRelease
```
Pastikan `NEXUS_BASE_URL` dan aturan ProGuard (`proguard-rules.pro` dengan aturan `org.webrtc.**`) tetap dipertahankan pada build Release.
