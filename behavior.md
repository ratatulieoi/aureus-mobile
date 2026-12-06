# Alur perilaku Aureus native

Dokumen ini mencatat perilaku pada source Kotlin dan Jetpack Compose yang belum dirilis. `v2.5.6` tetap rilis terakhir dengan React dan Capacitor. Pengguna belum menerima rewrite native ini. Perilaku berikut belum dibuktikan melalui build atau pengujian perangkat Android.

[PROJECT.md](PROJECT.md) memuat referensi teknis dan status validasi. [Kontrak rewrite](.pi/plans/native-rewrite-contract.md) memuat cakupan yang disetujui dan syarat sebelum rilis. Temuan review core, UI, migrasi, dan layanan Android telah diselesaikan berdasarkan inspeksi source. Inspeksi lintas modul telah memeriksa deklarasi, pemanggil, impor, manifest, dan resource tanpa menemukan penghambat konkret pada source. Hasil ini bukan persetujuan kompilasi. Inspeksi source bukan bukti eksekusi native.

## Identitas dan navigasi

Aureus mempertahankan nama dan logo asli. Warna aksi utama memakai biru `#285AA8` pada tema terang dan biru muda `#A9C8FF` pada tema gelap. Latar memakai `#F3F0E9` dan `#141916`. Warna asli pada logo tetap dipertahankan. Merah menandai kesalahan atau tindakan menghapus, bukan pengeluaran biasa.

Antarmuka berbahasa Indonesia. Navigasi bawah memiliki tiga tujuan:

- Ringkasan;
- Riwayat;
- Pengaturan.

Tombol `Catat` membuka formulir transaksi. Menekan kategori pada Ringkasan membuka formulir dengan jenis dan kategori tersebut terkunci. Tombol `Isi dengan suara` tersedia di formulir. Pengguna tidak perlu menahan kategori atau menggeser halaman untuk memakai fungsi utama.

Tidak ada halaman atau tautan untuk CSV, laporan bulanan, pengelolaan langganan, atau pengelolaan pengingat. Data langganan dan pengingat lama tetap disimpan. Tidak ada avatar atau tombol tambah nonaktif dari antarmuka lama.

## Membuka data dan pemulihan

Aureus memeriksa penyimpanan sebelum menampilkan Ringkasan. Saat perpindahan data lama memerlukan konversi, layar menampilkan sumber, lokasi kolom, dan penjelasan perubahan. Pengguna meninjau dan menyetujui perubahan sebelum Aureus menyimpan hasil migrasi.

Jika pembacaan atau validasi gagal, Aureus menampilkan pemulihan dan menonaktifkan pencatatan. Kegagalan tidak ditampilkan sebagai daftar transaksi kosong. Pilihan yang tersedia adalah:

- mencoba membaca ulang;
- membagikan arsip migrasi asli jika tersedia;
- memilih backup JSON untuk penggantian yang dikonfirmasi.

Tidak ada penghapusan otomatis atau tombol reset sekali tekan. Arsip sumber tetap disimpan setelah migrasi atau pemulihan. Arsip migrasi berbeda dari backup JSON 6.0.

## Ringkasan

Ringkasan dimulai dengan Pengeluaran dan `Hari ini`. Total jenis aktif tampil sebagai angka utama. Total jenis lain tampil sebagai pendamping. Pengguna dapat mengganti jenis tanpa mengubah periode.

Tombol periode membuka pilihan hari ini, 7, 14, 30, 90, 180, atau 365 hari terakhir, semua hingga hari ini, serta pilihan bulan. Rentang hari mencakup hari ini. Pemilihan bulan memakai kontrol bulan dan tahun, lalu tombol `Pilih`. Menutup pemilih tidak mengubah periode.

Periode mengubah total pemasukan, total pengeluaran, jumlah Rupiah kategori, dan jumlah catatan kategori. Urutan kategori tetap mengikuti frekuensi pemakaian sepanjang waktu. Jika frekuensi sama, urutan mengikuti daftar kategori. Source native menampilkan seluruh daftar kategori, bukan lima kategori dengan tombol perluas dari UI lama.

Kategori tanpa transaksi pada periode tersebut menampilkan Rp0 dan nol catatan. Mengganti filter tidak mengubah data. Source memperbarui waktu saat aplikasi kembali aktif, melewati tengah malam, atau menerima perubahan tanggal, jam, dan zona waktu.

## Catat dan ubah transaksi

Formulir dari `Catat` menyediakan pilihan jenis dan kategori. Formulir dari baris kategori mengunci keduanya. Transaksi baru memakai tanggal hari ini, meskipun Ringkasan menampilkan periode lain. Input normal memberi fokus awal pada nominal.

Nominal memakai Rupiah tanpa pecahan. Awalan `Rp` tetap terlihat dan angka memakai pemisah ribuan Indonesia. Nilai yang valid adalah Rp1 sampai Rp999.999.999.999.999. Deskripsi wajib diisi, bukan hanya spasi, dengan batas 500 karakter. Tanggal harus valid dan tidak boleh setelah hari ini.

`Pakai catatan sebelumnya` menyediakan paling banyak sepuluh pasangan nominal dan deskripsi berbeda dari jenis dan kategori yang sama. Daftar tidak mengikuti periode Ringkasan. Memilih catatan hanya mengisi nominal dan deskripsi. Tanggal tetap dan transaksi belum tersimpan.

Pada saat mengedit, pilihan kategori mengikuti jenis transaksi dan daftar kategori tersimpan. Kategori asli yang telah dihapus, termasuk kategori sistem `Langganan`, tetap dapat dipertahankan pada jenis aslinya. Mengganti jenis mengosongkan pilihan kategori agar pengguna memilih sendiri.

Transaksi hanya tersimpan setelah pengguna memilih `Simpan`. Selama penyimpanan, formulir mencegah pengiriman berulang dan penutupan. Pesan berhasil serta penutupan formulir mengikuti hasil komit penyimpanan. Jika penyimpanan gagal, formulir tetap terbuka dengan pesan kesalahan.

Transaksi di luar periode Ringkasan tetap masuk ke riwayat tanpa mengubah total periode tersebut. Transaksi baru dapat mengubah urutan kategori sepanjang waktu. Menutup atau membatalkan formulir membuang perubahan yang belum disimpan tanpa membuat transaksi baru.

## Input suara

Pengguna memilih `Isi dengan suara` untuk memulai pengenalan. Aureus meminta izin mikrofon setelah tindakan tersebut, bukan saat aplikasi dibuka. Layanan pengenalan Android dapat memakai jaringan. Aureus tidak menjanjikan pengenalan offline.

Satu sesi mendengarkan satu ucapan. `Selesai bicara` meminta layanan berhenti mendengarkan dan menunggu hasil. Pengenalan tidak berulang otomatis. Hasil yang tersedia ditampilkan agar pengguna dapat memeriksa nominal dan deskripsi.

`Gunakan dan periksa` menyalin hasil ke formulir. Jenis, kategori, dan tanggal tidak berubah. Pengguna tetap harus memilih `Simpan`. Suara tidak pernah menyimpan transaksi secara otomatis.

Jika izin ditolak, layanan tidak tersedia, ucapan tidak terbaca, atau terjadi kesalahan, pengguna tetap dapat mengetik. Bagian hasil yang berhasil dikenali tetap tersedia untuk diperiksa. Pengguna dapat mencoba lagi secara eksplisit atau melanjutkan secara manual.

## Riwayat dan penghapusan

Riwayat menyediakan pencarian deskripsi atau kategori, filter bulan atau `Semua bulan`, jenis, dan kategori. `Hapus filter` mengembalikan pencarian serta filter awal. Filter riwayat tidak mengubah periode Ringkasan atau data tersimpan.

Transaksi diurutkan dari waktu terbaru dan dikelompokkan per hari menurut zona waktu perangkat. `Semua bulan` mencakup seluruh riwayat tersimpan, termasuk transaksi masa depan dari impor. Tampilan membedakan belum ada catatan dengan tidak ada hasil pencarian.

Menekan transaksi membuka formulir edit. `Hapus catatan` meminta konfirmasi sebelum penghapusan. Membatalkan konfirmasi mempertahankan transaksi. Penyimpanan perubahan atau penghapusan tidak menghapus data langganan dan pengingat yang tersembunyi.

## Pengaturan dan kategori

Pengaturan menyediakan `Kategori`, `Backup & pulihkan`, `Tampilan`, dan informasi privasi. Pilihan tampilan adalah `Ikuti sistem`, `Terang`, dan `Gelap`. Pilihan tema disimpan di perangkat.

Kategori dapat ditambah menurut jenis Pemasukan atau Pengeluaran dan dihapus setelah konfirmasi. Nama wajib diisi dan harus unik pada jenis yang sama. Tidak ada penggantian nama kategori. Menghapus kategori menghilangkannya dari pilihan baru tanpa menghapus atau memindahkan transaksi lama.

`Langganan` adalah kategori sistem untuk catatan otomatis. Pengguna tidak dapat menambahkannya sebagai kategori pengeluaran manual. Kategori buatan pengguna ikut dalam backup.

## Backup dan pulihkan

`Bagikan backup JSON` menyiapkan backup versi 6.0 melalui menu berbagi Android. Backup memuat transaksi, kategori, langganan, aturan pengingat, dan preferensi pengingat. Membuka menu berbagi belum membuktikan bahwa pengguna telah menyimpan salinan di tempat tujuan.

`Pilih backup untuk dipulihkan` membuka pemilih dokumen Android. Aureus mendukung versi 2.0 sampai 6.0. Memilih berkas belum mengubah data. Sebelum konfirmasi, Aureus menampilkan jumlah transaksi, langganan, dan pengingat saat ini serta dari backup, jika data saat ini dapat dibaca. Peringatan menjelaskan data lama yang tidak tersedia atau konversi kompatibilitas.

Backup 2.0 hanya berisi transaksi. Penggantian dengan versi tersebut menghapus langganan, pengingat, dan kategori khusus saat ini. Versi lain mengikuti data yang tersedia pada format masing-masing. Backup 6.0 mempertahankan catatan fitur tersembunyi. Backup tidak valid ditolak tanpa penerapan sebagian.

`Ganti seluruh data` mengganti data, bukan menggabungkannya. Pemulihan mempertahankan aturan pengingat dari backup tetapi mematikan pengirimannya. Tidak ada kontrol untuk mengaktifkan pengiriman kembali dalam cakupan ini. Jika data sudah tersimpan tetapi pembatalan pengingat gagal, Aureus menampilkan peringatan dan pilihan mencoba lagi, bukan mengklaim pembatalan berhasil.

Membatalkan pemilih atau konfirmasi tidak mengganti data. Arsip migrasi asli tetap tersedia jika sebelumnya berhasil dibuat.

## Catatan otomatis yang dipertahankan

Langganan lama tetap dapat menghasilkan catatan pengeluaran saat aplikasi dibuka atau kembali aktif. Source juga memproses pergantian hari selama aplikasi terbuka. Langganan Rp0 memajukan jadwal tanpa membuat transaksi Rp0.

Jika satu langganan memerlukan lebih dari 1.000 kejadian dalam satu proses, Aureus tidak membuat riwayat sebagian untuk langganan tersebut. Jadwalnya tetap dan pengguna mendapat peringatan.

Pengingat yang sebelumnya aktif mengikuti izin Android. Tidak ada permintaan izin notifikasi saat membuka aplikasi dan tidak ada layar pengelolaan pengingat. Pengiriman memakai alarm tidak tepat waktu dan dapat tertunda oleh Android. Source mempertahankan penerima pengingat lama serta proses pengalihan ke layanan native. Pengalihan saat upgrade dan pengiriman nyata belum diverifikasi.

## Privasi dan bukti yang masih diperlukan

Data keuangan disimpan di perangkat. Tidak ada akun, sinkronisasi, analitik, atau server Aureus. Android cloud backup dan transfer data aplikasi dinonaktifkan. Pengguna dapat membagikan salinan JSON secara eksplisit.

Source memakai label Indonesia, kontrol Material 3, penyesuaian area sistem, dan area papan ketik. Urutan Kembali yang disetujui menutup papan ketik dahulu, lalu lapisan teratas, lalu halaman utilitas, sebelum keluar dari tujuan utama. Urutan tersebut, TalkBack, ukuran font besar, kontras kedua tema, dan pengaturan animasi masih memerlukan pengujian Android.

Build native, upgrade dengan tanda tangan yang sama, pemulihan saat proses terhenti, input suara, impor dan berbagi berkas, serta pengingat belum memiliki bukti perangkat. Hasil pemeriksaan statis npm dan 140 tes TypeScript lama bukan bukti bahwa perilaku Kotlin sudah berjalan.
