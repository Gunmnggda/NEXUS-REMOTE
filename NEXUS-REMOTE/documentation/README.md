# NEXUS REMOTE — Live Screen, Remote Control & Remote App Locker

NEXUS REMOTE adalah sistem pengendalian dan pemantauan perangkat Android jarak dekat (Wi-Fi lokal / Direct LAN) maupun jarak jauh (Internet HTTPS/WSS + WebRTC DTLS-SRTP) yang terdiri dari dua aplikasi Android dan satu server signaling/relay aman:

- **NEXUS REMOTE (`android-controller`)**: Aplikasi pengendali utama yang juga menanamkan APK NEXUS Agen di dalamnya agar mudah dibagikan/diunduh tanpa mencari link terpisah, dilengkapi halaman **Live Screen**, **App Locker**, **Monitor Perangkat**, dan **Kendali Perangkat**.
- **NEXUS (`android-agent`)**: Aplikasi pendamping di perangkat target (`MediaProjection` foreground service untuk Live Screen atas persetujuan eksplisit, `AccessibilityService` untuk Auto Force Close dan gestur kendali sentuh atas izin eksplisit, `DevicePolicyManager`, `CameraManager`, `AudioManager`).
- **Backend Signaling & Admin Web Console (`server.ts` / `NEXUS-REMOTE/backend`)**: Server Node.js + Express + WebSocket (`ws`) untuk autentikasi multi-pengguna, signaling WebRTC (`live:*`), konfigurasi STUN/TURN, dan panel analitik admin (terkunci PIN 6-digit server-side).
- **Database & Deployment**: Skema PostgreSQL (`database/schema.sql`), `Dockerfile`, `docker-compose.yml`, serta paket siap deploy Wispbyte.

## Fitur Live Screen & Remote Control (Persetujuan Eksplisit)

1. **Live Screen Streaming (WebRTC + MediaProjection)**:
   - Menangkap layar perangkat Agent secara real-time melalui `MediaProjection` + `ScreenCapturerAndroid` (`ForegroundService` tipe `mediaProjection`) dan mengirimkannya lewat WebRTC DTLS-SRTP ke Controller (`SurfaceViewRenderer`).
   - Mendukung penyesuaian orientasi portrait/landscape, pemantauan kualitas `getStats()` (RTT, packet loss, jitter, bitrate, FPS, frame drops), dan Adaptive Quality (`HIGH`, `BALANCED`, `LOW`) dengan hysteresis anti-flicker.
2. **Dual Connection Mode**:
   - **Direct LAN** ketika probe TCP lokal ke kandidat host Agent berhasil.
   - **Direct WebRTC (P2P)** melalui STUN ketika berada di jaringan berbeda.
   - **TURN Relay** sebagai fallback bila NAT simetris menghalangi P2P langsung.
3. **Remote Control Engine**:
   - Mendukung Tap, Double Tap, Long Press, Swipe, Scroll, Back, Home, Recents, dan Text Input (`ACTION_SET_TEXT`).
   - Memerlukan persetujuan eksplisit **terpisah** dari izin lihat layar, validasi token sesi + anti-replay (`seq` + `nonce`), tidak melewati layar kunci (`KeyguardManager.isKeyguardLocked`), dan menolak pengisian teks ke kolom kata sandi (`isPassword`).

## Batasan API Android Standar

1. **MediaProjection & Persetujuan**: Android mewajibkan dialog izin sistem `MediaProjection` pada setiap awal sesi screen sharing serta notifikasi aktif `ForegroundService` agar pengguna selalu tahu layar sedang dibagikan dan dapat menghentikannya kapan saja.
2. **Restart & Shutdown**: Android membatasi `DevicePolicyManager.reboot()` hanya untuk perangkat **Device Owner**, sedangkan Shutdown penuh memerlukan hak sistem/OEM.
3. **Accessibility Service**: Diperlukan diaktifkan oleh pemilik perangkat untuk Auto Force Close pengunci aplikasi dan eksekusi gestur kendali jarak jauh (`android:canPerformGestures="true"`).
