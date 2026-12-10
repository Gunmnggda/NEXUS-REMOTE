# NEXUS REMOTE — Remote Device Control & Remote App Locker

NEXUS REMOTE adalah sistem pengendalian perangkat Android jarak dekat (Wi-Fi lokal) maupun jarak jauh (Internet HTTPS/WSS) yang terdiri dari dua aplikasi Android dan satu server relay aman—tanpa fitur live screen atau screen mirroring.

## Struktur Proyek

- `android-controller/` — Aplikasi Android utama (Kotlin + Jetpack Compose Material 3 + Glassmorphism UI) untuk mengendalikan HP target dan mengelola App Locker.
- `android-agent/` — Aplikasi Android target (`AccessibilityService`, `DevicePolicyManager`, `CameraManager`, `AudioManager`, `ForegroundService`, dan layar penghalang `AppLockOverlayActivity`).
- `backend/` — Server relay Node.js + Express + WebSocket (`ws`) + autentikasi Bearer token & hashing `scrypt`.
- `database/` — Skema PostgreSQL (`schema.sql`) untuk perangkat, status kunci aplikasi, sesi, dan audit log.
- `deployment/` — `Dockerfile`, `docker-compose.yml`, dan konfigurasi Nginx HTTPS/WSS.
- `documentation/` — Panduan instalasi, izin Android, pairing dua HP, App Lock, dan Emergency PIN.
- `.github/workflows/` — Pipeline GitHub Actions untuk build APK Debug & Release otomatis.

## Batasan API Android Standar

1. **Restart & Shutdown**: Android membatasi `DevicePolicyManager.reboot()` hanya untuk perangkat dengan status **Device Owner** (`dpm set-device-owner`), sedangkan Shutdown penuh memerlukan aplikasi bertanda tangan sistem/OEM. Pada perangkat biasa tanpa hak tersebut, tombol terkait dinonaktifkan secara transparan.
2. **App Lock Enforcement**: Pada perangkat non-Device-Owner, deteksi aplikasi aktif menggunakan `AccessibilityService` (`TYPE_WINDOW_STATE_CHANGED`) ditambah izin Display Over Other Apps (`SYSTEM_ALERT_WINDOW`) untuk menampilkan halaman penghalang `App Locked`. Izin harus diberikan secara eksplisit oleh pengguna di Pengaturan Android.
