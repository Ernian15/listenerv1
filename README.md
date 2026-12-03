# Money Tracker 2.1 (Android, CNY/IDR, offline-first)

## Cara mendapatkan APK
1. Buat repo GitHub baru, upload seluruh isi folder ini (atau `git push`).
2. Tab **Actions → Build APK → Run workflow** (otomatis jalan saat push).
3. Unduh artifact `MoneyTracker-debug-apk` → `app-debug.apk` → install di HP (Android 13+).
Alternatif: buka folder di Android Studio (Koala+) lalu Build > Build APK.

## Izin
- **Notification Access** (Smart Listener): Pengaturan > Notifikasi > Akses notifikasi. Karena APK di-install manual, Android 13+ memblokirnya: App info > menu ⋮ > *Allow restricted settings*, lalu aktifkan.
- **POST_NOTIFICATIONS**: notifikasi lokal. **INTERNET**: hanya untuk kurs Frankfurter.
- Baterai: set "No restrictions"; di HP China aktifkan auto-start.

## Panduan singkat
- Akun contoh sudah dibuat (Alipay, WeChat Pay, BoC, Cash, BSI, Jago, blu). Atur saldo awal di Settings > Accounts. Akun bertipe ALIPAY/WECHAT menerima pembayaran terdeteksi.
- Smart Listener: Settings > Smart Payment Listener > beri akses > aktifkan. Default mode **Confirmation**; ganti ke Auto Record bila sudah yakin.
- Transfer antar-akun & setoran tabungan tidak dihitung sebagai pemasukan/pengeluaran.
- Kurs: Frankfurter `/v2/rate/cny/idr` (fallback `/v1/latest`), disimpan lokal; status Updated / Offline / Stale (>48 jam).
- Backup/Restore = salin file database; CSV export di Reports & Settings.

## Suara (TextToSpeech)
Settings > Voice announcement: aktifkan, pilih Bahasa Indonesia / English / 中文, tekan *Test voice*. Saat Alipay/WeChat Pay terdeteksi, nominal dibacakan (juga saat app tertutup, selama listener aktif). Memakai TTS bawaan Android dengan suara offline bila tersedia; jika bahasa belum ada, pasang data suara di Android Settings > Text-to-speech.

## Tampilan
Ikon vector (material-icons-extended) tanpa emoji, tile ikon 40dp dengan tint 12%, kartu hairline, angka tabular (tnum), hero saldo CNY besar + IDR redup, bottom nav filled/outlined, FAB ikon Add.

## Batasan jujur
- Redaksi notifikasi Alipay/WeChat berbeda antar versi/ROM. Parser (`Logic.kt > Parser`) sudah diuji pada contoh teks, **belum pada notifikasi asli**. Gunakan "Test the parser" di halaman Smart Listener lalu sesuaikan kata kunci jika perlu. Yang tidak dikenali masuk Pending.
- Filter tanggal berupa preset (Hari ini/7 hari/Bulan ini), bukan rentang bebas.
- Alert anggaran otomatis hanya untuk batas total; budget per kategori ditampilkan dengan status Normal/Warning/Exceeded.

## Hasil pengujian (yang benar-benar dijalankan)
`jvm-tests/run.sh` — 28 cek PASS: format ¥/Rp, konversi kurs, parsing nominal, parser Alipay/WeChat (expense, income, refund, batal, chat diabaikan, tanpa nominal), rentang periode, saldo = awal + masuk − keluar ± transfer, transfer bukan income/expense, refund mengurangi pengeluaran, kurs historis tidak berubah saat kurs baru, nominal asli tetap.
Kalimat TTS (id/en/zh) juga diuji di JVM. **Belum diuji** (butuh HP/emulator): UI, Room, listener di background, notifikasi, backup/restore, jaringan kurs. Daftar uji penerimaan di spesifikasi nomor 23 perlu dijalankan di perangkat.
