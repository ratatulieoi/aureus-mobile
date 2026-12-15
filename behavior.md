# Alur perilaku Aureus

Rilis saat ini adalah [v2.5.6](https://github.com/ratatulieoi/aureus-mobile/releases/tag/v2.5.6). Versi Android native **0.1.0** belum dirilis. Setelah langkah pencadangan di v2.5.6, dokumen ini menjelaskan rancangan alur 0.1.0. Integrasi layar, izin Android, migrasi, dan pembaruan masih perlu diuji. [PROJECT.md](PROJECT.md) menjelaskan penyimpanan, proses build, dan syarat rilis.

## Sebelum beralih dari v2.5.6

Aureus menyimpan data keuangan di perangkat. Tidak ada sinkronisasi ke server. Cadangan otomatis Android dan pemindahan data aplikasi antarperangkat dinonaktifkan.

1. Di v2.5.6, buka menu tiga titik lalu pilih **Backup & pulihkan**.
2. Pilih **Buat file backup**. Simpan berkas JSON di tempat pribadi di luar aplikasi.
3. Periksa apakah berkas tersimpan dan dapat dibuka. Munculnya menu berbagi belum berarti berkas sudah tersimpan.
4. Catat jumlah transaksi dan langganan untuk diperiksa setelah migrasi. Simpan cadangan asli sampai data sudah cocok.

v2.5.6 tidak memeriksa atau memasang pembaruan secara otomatis. Setelah versi native dirilis, unduh `aureus.apk` dari [GitHub Releases Aureus](https://github.com/ratatulieoi/aureus-mobile/releases). Pilih APK rilis, bukan arsip kode sumber atau APK debug.

Nama versi berubah menjadi 0.1.0, tetapi kode versi Android harus lebih tinggi dan tanda tangan digital harus sama. Buka APK pada perangkat yang sama. Konfirmasikan hanya jika Android menawarkan pembaruan Aureus yang sudah terpasang. Jika Android menolak pembaruan atau menawarkan pemasangan terpisah, hentikan proses. Periksa sumber APK dan simpan cadangan lama.

## Migrasi dan pemulihan

Saat pertama dibuka setelah pembaruan, Aureus membaca data lama di perangkat. Transaksi dan langganan lama masuk ke akun **Utama** dengan saldo awal Rp0. Migrasi mempertahankan pilihan pengingat. Izin Android tetap berlaku terpisah.

- Jika muncul rincian perubahan, periksa sebelum menyetujui migrasi. Setelah migrasi, cocokkan riwayat, jumlah transaksi, dan jadwal langganan. Buka kembali aplikasi untuk memastikan data tetap ada.
- Jika data lama tidak terbaca atau dua sumber berbeda, jangan ganti data dengan daftar kosong. Simpan arsip pemulihan jika tersedia. Jika Android System WebView tidak tersedia, periksa atau perbarui komponen itu lalu coba lagi.
- Jika data tetap tidak cocok, pertahankan arsip dan cadangan asli. Saat melaporkan masalah, sebutkan versi aplikasi dan pesan kesalahan tanpa melampirkan data keuangan.

### Memulihkan cadangan JSON

Pemulihan **mengganti seluruh data**, bukan menggabungkannya. Perubahan sejak cadangan dibuat akan hilang. Jika data saat ini masih dapat dibuka, buat cadangan terpisah sebelum melanjutkan.

1. Di **Pengaturan**, buka **Cadangkan dan pulihkan**. Jika aplikasi berhenti di layar pemulihan, gunakan pilihan pemulihan di layar itu.
2. Pilih cadangan JSON Aureus. CSV laporan dan arsip pemulihan bukan cadangan yang dapat diimpor.
3. Periksa versi, jumlah data, dan peringatan. Jika ada yang tidak sesuai, batalkan. Berkas yang gagal diperiksa tidak boleh mengganti data.
4. Konfirmasikan hanya jika seluruh data boleh diganti. Periksa kembali aturan pengingat. Pengiriman notifikasi tetap mati sampai diaktifkan kembali.

Batas ukuran cadangan JSON UTF-8 untuk impor dan ekspor adalah 16 MiB. Jika berkas melebihi batas, simpan berkas asli. Jangan memotong isinya. Berkas cadangan, arsip, dan CSV memuat data pribadi. Bagikan hanya ke tujuan tepercaya.

| Versi cadangan | Isi dan dampak pemulihan |
| --- | --- |
| `2.0` | Hanya transaksi. Langganan lama tidak ikut kembali. |
| `3.0` | Termasuk langganan. Kategori kembali ke daftar bawaan. |
| `4.0` | Termasuk kategori, belum ada pengingat. |
| `5.0` | Aturan lama diubah menjadi pengingat langganan. Periksa peringatan tentang aturan yang digabung atau dilewati. |
| `6.0` | Format v2.5.6. Termasuk pengingat dan kaitannya dengan langganan. Periksa peringatan jika ada kaitan yang tidak valid. |
| `7.0` | Format ekspor native. Termasuk akun, transfer, favorit, anggaran, tanggal awal anggaran, dan tema. |

Jika cadangan lebih lama dari `7.0`, semua transaksi dan langganan masuk ke akun **Utama** dengan saldo awal Rp0. Akun lain, favorit, dan anggaran saat ini tidak dipertahankan. v2.5.6 tidak dapat membaca cadangan `7.0`.

## Beranda dan periode

Navigasi bawah berisi **Beranda**, **Riwayat**, **Langganan**, dan **Laporan**. Tombol **Tambah transaksi** terpisah dari keempat halaman. **Pengaturan** memuat akun, anggaran, kategori, pengingat, cadangan, dan tema. Pilihan tema adalah **Ikuti sistem**, **Terang**, dan **Gelap**.

Beranda dimulai dengan **Pengeluaran** dan **Hari ini**. Pilih **Pemasukan** untuk mengganti angka utama dan daftar kategori tanpa mengubah periode.

- Ketuk label periode untuk memilih bulan kalender. Tahan label untuk memilih rentang hari atau **Semua**.
- Rentang 1, 7, 14, 30, 90, 180, atau 365 hari mencakup hari ini. Misalnya, **7 hari** mencakup hari ini dan enam hari sebelumnya. **Semua** mencakup transaksi sampai hari ini.
- Periode menentukan total, nominal, dan jumlah transaksi tiap kategori. Urutan kategori mengikuti frekuensi pemakaian sepanjang riwayat. Jika frekuensinya sama, urutan mengikuti daftar kategori.

Tanggal transaksi mengikuti zona waktu perangkat. Tanggal jatuh tempo langganan mengikuti kalender setempat. Bulan kalender mencakup seluruh bulan, termasuk transaksi bertanggal mendatang yang sudah tercatat. Saldo akun dan pemakaian anggaran hanya menghitung transaksi sampai hari ini.

## Mencatat transaksi

1. Ketuk kategori di Beranda untuk memakai jenis dan kategori tersebut. Untuk memilih sendiri atau mencatat transfer, gunakan **Tambah transaksi**.
2. Pilih akun. Isi nominal dan deskripsi. Tanggal awal adalah hari ini, terlepas dari periode Beranda. Untuk transaksi manual baru, pilih hari ini atau tanggal lampau.
3. Periksa isian lalu pilih **Simpan**. Transaksi di luar periode aktif tetap masuk ke Riwayat tanpa mengubah total periode itu.

Nominal transaksi dan anggaran harus berupa Rupiah bulat dari Rp1 sampai Rp999.999.999.999.999. Biaya transfer dan langganan boleh Rp0. Nama akun, kategori, dan langganan paling panjang 100 karakter. Deskripsi wajib diisi dan paling panjang 500 karakter.

### Kalkulator dan suara

Kalkulator menerima `+`, `−`, `×`, dan `÷` hingga 128 karakter. Perkalian dan pembagian didahulukan. Contoh, `10.000 + 2 × 5.000` menghasilkan Rp20.000. Aureus tidak membulatkan hasil pecahan. Perbaiki hitungan yang belum selesai, pembagian dengan nol, atau hasil di luar batas sebelum menyimpan.

Untuk memakai suara, tahan kategori atau pilih mikrofon. Izinkan akses mikrofon hanya jika ingin mendikte. Layanan pengenal ucapan Android dapat mengirim audio ke server penyedia. Jika izin ditolak atau layanan tidak tersedia, isi formulir secara manual.

Suara hanya mengusulkan nominal dan deskripsi. Ucapan tidak mengubah jenis, kategori, akun, atau tanggal. Jika nominal meragukan, isi sendiri. Hasil suara dan kalkulator tidak menyimpan transaksi.

### Riwayat, favorit, dan kategori

Di **Riwayat**, gabungkan pencarian deskripsi atau kategori dengan filter bulan, jenis, kategori, dan akun. Transaksi terbaru muncul lebih dahulu. Pilih transaksi untuk mengedit, mengulang, atau menyimpannya sebagai favorit. Periksa transaksi sebelum mengonfirmasi penghapusan.

Favorit menyimpan salinan, bukan pembayaran terjadwal. Favorit dan pengulangan membuka isian baru untuk diperiksa. Saran transaksi sebelumnya memuat paling banyak sepuluh pasangan nominal dan deskripsi berbeda untuk jenis dan kategori yang sama. Saran tidak mengikuti periode Beranda.

Di **Pengaturan**, pilih **Kelola kategori**. Nama harus berbeda dalam jenis yang sama. Hapus anggaran terkait sebelum menghapus kategori. Riwayat dan favorit tetap tersimpan. Saat mengedit transaksi lama, kategori asli boleh dipertahankan pada jenis aslinya. Untuk transaksi baru atau perubahan jenis, pilih kategori yang masih tersedia.

## Akun, transfer, dan anggaran

Saldo awal akun boleh negatif. Besar saldo awal, biaya transfer, dan biaya langganan tidak boleh melebihi batas nominal transaksi. Akun utama dan akun yang masih dipakai oleh transaksi, favorit, atau langganan tidak dapat dihapus.

Transfer harus memakai dua akun berbeda. Contoh, transfer Rp100.000 dengan biaya Rp2.500 mengurangi saldo sumber Rp102.500 dan menambah saldo tujuan Rp100.000. Hanya Rp2.500 yang masuk pengeluaran **Biaya transfer**. Riwayat kedua akun merujuk ke satu transaksi. Saldo awal dan pokok transfer bukan pemasukan atau pengeluaran.

Anggaran berulang per kategori pengeluaran. Pilih tanggal awal 1 sampai 31. Jika tanggal itu tidak ada, Aureus memakai hari terakhir bulan tersebut. Misalnya, dengan tanggal awal 31, periode Februari 2024 berlangsung dari 29 Februari sampai 30 Maret. Sisa negatif berarti pengeluaran melebihi anggaran.

Di **Laporan**, pilih bulan kalender untuk melihat ringkasan atau mengekspor CSV. Ketuk kategori untuk melihat transaksi terkait di Riwayat. Selisih pemasukan dan pengeluaran bulan itu bukan saldo seluruh akun. CSV memuat ringkasan, transaksi, akun, tujuan transfer, dan biaya.

## Langganan dan pengingat

Pilih akun, biaya, tanggal mulai, dan siklus 1 sampai 36.600 hari. Jika pembayaran pertama dipilih, Aureus mencatat pengeluaran pada tanggal mulai, meskipun tanggal itu belum tiba. Jatuh tempo berikutnya adalah tanggal mulai ditambah satu siklus. Aureus hanya mencatat pengeluaran, tidak mengirim uang ke penyedia layanan.

Saat memeriksa jadwal, Aureus mencatat setiap perpanjangan berbayar sampai hari ini pada tanggal jatuh temponya. Pemeriksaan ulang tidak menggandakan tagihan yang sama. Langganan gratis tetap maju tanpa transaksi Rp0. Jika lebih dari 1.000 siklus tertunggak, jadwal langganan itu tidak maju dan tidak ada tagihan parsial. Periksa tanggal dan siklusnya.

Urutan langganan ikut tersimpan dalam cadangan. Menghapus langganan tidak menghapus riwayat atau aturan pengingat. Aureus hanya melepas kaitan langganan itu dari aturan.

Di **Pengaturan**, buka **Pengingat langganan**. Pilih langganan, jarak 0 sampai 36.600 hari sebelum jatuh tempo, dan jam setempat. Nilai 0 berarti hari jatuh tempo. Satu aturan dapat dipakai beberapa langganan. Judul dan pesan dapat memuat `{name}`, `{amount}`, dan `{due}`. Isi notifikasi bisa terlihat di layar terkunci.

Aktifkan pengingat jika ingin menerima notifikasi. Android 13 atau lebih baru memerlukan izin notifikasi. Jika pengingat tidak muncul, periksa izin Aureus dan kanal pengingat di Android. Aureus menjadwalkan paling banyak 64 pengingat tertunda. Android dapat menunda pengiriman. Izin alarm tepat waktu tidak diperlukan. Kegagalan pengiriman tidak membatalkan transaksi.

## Pembaruan setelah beralih ke versi native

Alur ini masih menunggu verifikasi. Pemeriksaan otomatis hanya mencari informasi versi di GitHub tanpa mengirim data keuangan. Pengguna dapat mematikan pemeriksaan otomatis atau memeriksa sendiri di **Pengaturan**. Notifikasi pembaruan bersifat opsional dan terpisah dari pengingat langganan.

Unduhan memerlukan persetujuan pengguna. Periksa versi dan ukuran APK sebelum melanjutkan, terutama jika memakai kuota seluler. Jika pemeriksaan APK gagal, batalkan dan pertahankan versi yang terpasang. Jika Android meminta izin pemasangan, periksa sumbernya sebelum memberi izin. Android tetap meminta konfirmasi pemasangan.
