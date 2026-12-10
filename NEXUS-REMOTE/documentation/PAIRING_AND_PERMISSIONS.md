# Panduan Konfigurasi Izin & Pairing Dua HP

## 1. Persiapan Izin pada HP Target (NEXUS AGENT)

1. Pasang `nexus-agent.apk` di HP target.
2. Buka **NEXUS AGENT** dan ketuk tombol izin berikut:
   - **Accessibility**: Aktifkan **NEXUS App Locker Guard** di *Settings -> Accessibility -> Installed Services*.
   - **Overlay**: Izinkan *Display over other apps* untuk NEXUS AGENT.
   - **Device Admin (Opsional untuk Lock Screen)**: Aktifkan **NEXUS Device Policy** di *Settings -> Security -> Device admin apps*.
   - **Device Owner (Opsional untuk perangkat terkelola)**: Jalankan lewat ADB pada perangkat tanpa akun Google tertaut:
     `adb shell dpm set-device-owner com.nexusremote.agent/.service.NexusDeviceAdminReceiver`
   - **Battery Optimization**: Set ke *Unrestricted* agar `NexusForegroundService` tetap terhubung.

## 2. Proses Pairing QR Code & PIN (Dua HP Berbeda Jaringan)

1. Di HP pengendali, buka **NEXUS CONTROLLER** dan login dengan passcode Controller.
2. Ketuk **Add Device** -> server akan menghasilkan **QR Code** dan **6-digit Pairing PIN** (berlaku 5 menit).
3. Di HP target (**NEXUS AGENT**):
   - Pindai QR Code atau masukkan 6-digit PIN.
   - Tentukan **Owner Emergency PIN** (6–8 digit) untuk pemulihan darurat pemilik HP target.
   - Ketuk **Connect & Pair Device**.
4. Di **NEXUS CONTROLLER**, ketuk **Approve Pairing** pada antrean persetujuan.
5. Keduanya langsung tersambung melalui relay WebSocket `wss://` (berfungsi lintas jaringan internet maupun Wi-Fi lokal).
