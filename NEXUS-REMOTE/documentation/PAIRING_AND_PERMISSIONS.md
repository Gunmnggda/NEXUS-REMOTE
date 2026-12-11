# Panduan Konfigurasi Izin, Pairing & Live Screen Dua HP

## 1. Persiapan Aplikasi di HP Target (NEXUS)

1. Di HP Pengendali (**NEXUS REMOTE**), buka menu **Perangkat -> Bagikan / Unduh APK Agen** untuk mengirim APK **NEXUS** yang tertanam langsung ke HP target, lalu pasang.
2. Buka **NEXUS** di HP target dan aktifkan izin sesuai kebutuhan:
   - **Layanan Aksesibilitas (Wajib)**: Aktifkan **NEXUS Penjaga Kunci Aplikasi** di *Setelan -> Aksesibilitas*. Digunakan untuk Auto Force Close pengunci aplikasi serta menjalankan gestur **Remote Control** bila diizinkan saat sesi Live Screen.
   - **Bebas Penghemat Baterai (Wajib Latar)**: Izinkan berjalan di latar belakang tanpa pembatasan agar WebSocket tetap siaga.
   - **Admin Perangkat (Opsional)**: Hanya diperlukan untuk fitur Kunci Layar jarak jauh.
   - **Device Owner (Opsional via ADB)**: `adb shell dpm set-device-owner com.nexusremote.agent/.service.NexusDeviceAdminReceiver`.

## 2. Proses Pairing QR Code & PIN

1. Di **NEXUS REMOTE**, login atau buat akun Anda (username + password minimal 6 karakter).
2. Ketuk **Pasangkan HP Target Baru** -> tampil **QR Code** dan **PIN Pemasangan 6 Digit**.
3. Di HP target (**NEXUS**):
   - Pindai QR Code (alamat server terisi otomatis) atau masukkan PIN 6 digit.
   - Tentukan **PIN Darurat Pemilik** (6–8 digit).
   - Ketuk **Hubungkan & Pasangkan Perangkat**.
4. Setujui pemasangan di **NEXUS REMOTE**.

## 3. Cara Memulai Live Screen & Remote Control

1. Di **NEXUS REMOTE**, ketuk ikon **Live Screen** di header atau pilih dari Beranda / Kendali Perangkat.
2. Pilih mode permintaan:
   - **Hanya Lihat Layar**, atau
   - **Live Screen + Kendali Sentuh**.
3. Di HP target (**NEXUS**), muncul jendela persetujuan eksplisit:
   - Pemilik HP target dapat menolak, menyetujui **Hanya Lihat**, atau mencentang izin **Kendali Sentuh** (terpisah dan opsional).
   - Setelah mengetuk Izinkan, sistem Android menampilkan dialog resmi **MediaProjection** sebelum `NexusScreenShareService` mulai menayangkan layar.
4. Kapan saja, pemilik HP target dapat menekan **Cabut Kendali** atau **Hentikan Live** langsung dari notifikasi Android maupun beranda aplikasi **NEXUS**.
