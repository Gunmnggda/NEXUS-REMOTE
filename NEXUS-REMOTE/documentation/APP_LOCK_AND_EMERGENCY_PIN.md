# Panduan Remote App Locker & Dual Unlock System

## 1. Cara Kerja Remote App Locker

- Daftar aplikasi terpasang pada HP target disinkronkan secara otomatis ke Controller melalui event WebSocket `apps:sync`.
- Controller dapat mencari aplikasi, memfilter (`All`, `Locked`, `Unlocked`), memilih beberapa aplikasi sekaligus, dan menekan **Lock** / **Unlock**.
- Paket sistem kritis (`android`, `com.android.systemui`, `com.android.settings`, `com.android.phone`, `com.nexusremote.agent`) dilindungi oleh server dan Agent sehingga tidak dapat dikunci secara tidak sengaja.
- Ketika pengguna membuka aplikasi terkunci, `NexusAccessibilityService` mendeteksi perubahan jendela aktif dan meluncurkan `AppLockOverlayActivity` (layar penghalang **App Locked**). Penguncian disimpan di `EncryptedSharedPreferences` sehingga tetap berlaku walaupun aplikasi ditutup dan dibuka kembali atau HP di-restart.

## 2. Dual Unlock System

### A. Remote Unlock (Controller)
- Hanya Controller terautentikasi yang dapat mengirim perintah `UNLOCK_APPS`.
- Status langsung disinkronkan via WebSocket ke Agent dan dicatat beserta waktu & identitas Controller di tabel `audit_logs`.

### B. Owner Emergency PIN (Pemilik HP Target)
- Pemilik HP target dapat menekan **Owner Emergency PIN** di layar penghalang *App Locked*.
- PIN diverifikasi menggunakan hash `PBKDF2WithHmacSHA256` (di Android secara offline) dan `scrypt` (di backend) sehingga tetap bekerja saat Controller atau internet sedang offline.
- Dibatasi maksimal 5 percobaan gagal sebelum terkunci sementara selama 5 menit.
- **Batasan Keamanan**: Emergency PIN hanya membuka kunci aplikasi yang terkunci dan tidak pernah memberikan akses administrator atau kendali Controller.
