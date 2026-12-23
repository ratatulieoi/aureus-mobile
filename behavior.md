# Panduan Aureus

## Mulai mencatat

1. Unduh [aureus.apk](https://github.com/ratatulieoi/aureus-mobile/releases/latest/download/aureus.apk) dan pasang di perangkat Android Anda.
2. Buka Aureus. Pilih **Mulai baru**, lalu pilih folder pribadi dan izinkan Aureus mengaksesnya.
3. Di **Beranda**, ketuk **Pengeluaran**. Pilih **Transportasi** untuk mencatat ongkos perjalanan, misalnya.
4. Masukkan nominal. Untuk mencatat Rp12.000, ketuk `1`, `2`, lalu `000`.
5. Periksa akun dan tanggal. Pilih **Simpan** untuk kembali ke Beranda atau **Simpan dan lanjut** untuk mencatat transaksi berikutnya.

Aureus dimulai dengan satu akun Tunai bersaldo Rp0, lima kategori pengeluaran dan dua kategori pemasukan. Tidak ada transaksi contoh. Buka **Pengaturan > Akun** untuk mengisi saldo awal atau menambah akun.

## Penyimpanan lokal

Aureus menyimpan transaksi di perangkat tanpa akun daring. Jika Anda memilih folder, Aureus juga memperbarui dua berkas di folder `Aureus`:

| Berkas | Kegunaan |
| --- | --- |
| `Data.aureus` | Memulihkan data keuangan dan pengaturan pencatatan. |
| `Transaksi.csv` | Membaca transaksi semua bulan di aplikasi lembar kerja. Perubahan di CSV tidak masuk ke Aureus. |

Berkas di folder tidak terenkripsi. Pilih lokasi pribadi. Salinan di perangkat yang sama tidak melindungi data jika perangkat hilang atau rusak.

Jika Anda memilih **Hanya di perangkat ini**, menghapus aplikasi atau data aplikasi akan menghapus catatan Anda. Untuk menyimpan salinan di luar aplikasi, buka **Pengaturan > Penyimpanan lokal > Simpan ke folder**. Sebelum menghapus aplikasi, pastikan muncul pesan **Data dan CSV tersimpan di folder.**

Jika folder sudah terhubung, buka **Pengaturan > Penyimpanan lokal**.

- Pilih **Buka CSV** untuk membuka `Transaksi.csv` dari folder aktif dalam mode baca saja. Anda perlu aplikasi pembaca CSV di perangkat.
- Pilih **Pindah folder** untuk menyinkronkan data ke folder baru. Berkas di folder lama tetap ada.

Jika penyimpanan gagal, periksa ruang kosong dan izin folder. Pilih **Coba lagi** atau **Simpan salinan data**. Jika isi folder berubah di luar Aureus, periksa salinan di folder sebelum mengganti data apa pun.

### Memulihkan data setelah pemasangan ulang

1. Di layar sambutan, pilih **Buka data dari folder**. Pilih folder yang berisi `Data.aureus`.
2. Bandingkan jumlah transaksi, akun, dan langganan di berkas dengan data di perangkat. Periksa tanggal transaksi terakhir.
3. Jika isinya benar, pilih **Buka data ini**. Pemulihan mengganti semua data di perangkat. Aureus tidak menggabungkan kedua salinan.
4. Geser tombol panah sampai ujung lalu lepaskan. Jika Anda tidak bisa menggeser, pilih **Gunakan tombol**, centang pernyataan, lalu pilih **Ya, ganti semua data**.
5. Periksa **Pengaturan > Pengingat langganan**. Pemulihan menonaktifkan pengiriman pengingat langganan. Aktifkan lagi jika diperlukan.

Jika Anda hanya memiliki berkas `Data.aureus`, buka **Pengaturan > Penyimpanan lokal > Pemulihan data > Pilih berkas cadangan**. Periksa isinya sebelum memilih **Pulihkan cadangan**. Konfirmasi seperti pada langkah 4. Setelah itu, pilih kembali folder penyimpanan. Aureus menerima berkas cadangan format `7.0` hingga 16 MiB. CSV tidak dapat memulihkan data.

## Beranda dan kebiasaan mencatat

Angka utama menunjukkan pemasukan dikurangi pengeluaran selama periode yang Anda pilih. Ketuk angka itu untuk melihat saldo seluruh akun. Ketuk nama periode untuk memilih bulan, rentang hari, atau **Total**. Rentang **7 hari** mencakup hari ini dan enam hari sebelumnya.

Grafik menunjukkan pengeluaran sejak Senin. Ketuk batang untuk melihat nominal pada hari itu. Daftar transaksi hari ini dan grafik mingguan tidak mengikuti pilihan periode.

Ketuk tombol di samping judul grafik untuk melihat kalender pencatatan. Jika Anda mencatat transaksi kemarin pada hari ini, kalender menghitung aktivitas hari ini. Transfer dan perpanjangan otomatis tidak dihitung. Pembayaran langganan yang Anda catat sendiri ikut dihitung.

Jika tidak ada transaksi, Anda bisa menandai hari ini tanpa membuat transaksi Rp0. Anda bisa membatalkan tanda itu. Saat Anda mencatat pemasukan atau pengeluaran, catatan tersebut menggantikan tanda hari ini.

Di **Pengaturan**, aktifkan **Ingatkan mencatat pukul 20.00**. Pengaturan ini terpisah dari pengingat langganan. Jika kalender belum menunjukkan aktivitas hari ini dan Anda belum menandai hari tanpa transaksi, Aureus menjadwalkan notifikasi Android untuk pukul 20.00 waktu setempat. Android bisa mengirimnya lebih lambat.

Di Android 13 atau lebih baru, ketuk **Izinkan notifikasi** jika tombol itu muncul. Beri izin saat Android memintanya. Jika notifikasi diblokir, pilih **Buka setelan notifikasi**. Aktifkan notifikasi Aureus dan saluran **Pengingat Aureus** jika tersedia.

## Transaksi, riwayat, dan favorit

Ketuk **+** untuk mengetik atau tahan **+** untuk mendikte. Keduanya membuka pilihan **Pengeluaran**, **Pemasukan**, dan **Transfer**. Jika Anda menahan **+**, mikrofon baru aktif setelah Anda memilih pengeluaran atau pemasukan. Transfer selalu diisi secara manual.

Tanggal awal selalu hari ini. Anda dapat memilih tanggal yang sudah lewat. Jika catatan transaksi baru kosong, Aureus memakai nama kategori atau keterangan transfer. Ketuk **X** atau tekan **Kembali** untuk menutup formulir tanpa menyimpan. Jika papan ketik atau panel pilihan terbuka, **Kembali** menutupnya terlebih dahulu.

Aureus menambahkan titik pemisah ribuan saat Anda mengetik. Misalnya, `125000` tampil sebagai `125.000`. Nominal transaksi dan anggaran harus berupa rupiah bulat dari Rp1 sampai Rp999.999.999.999.999. Biaya transfer dan langganan boleh Rp0. Nama akun, kategori, dan langganan paling panjang 100 karakter. Catatan paling panjang 500 karakter.

Kalkulator menerima hingga 128 karakter. Perkalian dan pembagian didahulukan. Contoh, `10.000 + 2 × 5.000` menghasilkan Rp20.000. Aureus tidak membulatkan hasil pecahan. Perbaiki hitungan yang belum selesai atau pembagian dengan nol sebelum menyimpan.

Untuk mendikte pengeluaran atau pemasukan, Anda juga bisa menahan kategori atau mengetuk mikrofon di samping bintang pada kolom catatan. Mulai bicara saat muncul **Sedang mendengarkan**. Jika layanan pengenal ucapan melaporkan tingkat suara, grafik kecil mengikuti suara Anda. Ketuk tombol berhenti atau tunggu sampai Aureus selesai memproses suara. Layanan pengenal ucapan Android dapat mengirim audio ke penyedia layanan. Periksa nominal dan catatan sebelum menyimpan. Anda tetap bisa mengetik jika tidak memberi izin mikrofon.

Di **Riwayat**, cari catatan, kategori, atau akun. Gabungkan pencarian dengan filter bulan, jenis, kategori, dan akun. Ketuk transaksi untuk mengubah, menghapus, atau menyimpannya sebagai favorit. Ketuk favorit di **Catat cepat** untuk membuka formulir yang sudah terisi. Periksa isinya, lalu ketuk **Simpan** untuk mencatat transaksi baru.

Di **Pengaturan > Kategori**, Anda bisa menambah kategori, memilih ikon, dan mengubah nama. Hapus anggaran terkait sebelum menghapus kategorinya. Periksa jumlah transaksi yang terdampak sebelum mengonfirmasi.

Menghapus kategori tidak menghapus transaksi atau mengubah saldo. Buka **Pengaturan > Tanpa kategori** untuk memilih kategori pengganti. Titik merah menandai transaksi yang masih perlu Anda kelompokkan. Pemasukan dan pengeluaran baru wajib memiliki kategori.

## Saldo, anggaran, dan laporan

Saldo awal akun boleh negatif. Anda tidak bisa menghapus akun utama atau akun yang masih dipakai transaksi, favorit, atau langganan.

Transfer harus memakai dua akun berbeda. Transfer Rp100.000 dengan biaya Rp2.500 mengurangi saldo sumber Rp102.500 dan menambah saldo tujuan Rp100.000. Hanya Rp2.500 yang masuk pengeluaran **Biaya transfer**. Riwayat kedua akun merujuk ke satu transaksi.

Anggaran berulang per kategori pengeluaran. Pilih tanggal awal 1 sampai 31. Jika tanggal itu tidak ada, Aureus memakai hari terakhir bulan tersebut. Misalnya, dengan tanggal awal 31, siklus Februari 2024 berlangsung dari 29 Februari sampai 30 Maret. Sisa negatif berarti pengeluaran melebihi anggaran.

Di **Laporan**, pilih bulan kalender. Grafik lingkaran mulai dalam mode **3D**. Ketuk tombol **3D** atau **2D** untuk beralih tampilan. Aureus mengingat pilihan terakhir Anda. Ketuk bagian grafik atau nominal kategori untuk melihat rincian. Ketuk nama kategori untuk membuka Riwayat. **Ekspor CSV** menyimpan atau membagikan laporan bulan yang dipilih. Tanggal awal anggaran tidak mengubah periode laporan.

## Langganan dan pengingat

Pilih akun, biaya, tanggal mulai, dan siklus 1 sampai 36.600 hari. Jika tanggal mulai belum tiba, Aureus tidak mencatat pembayaran saat Anda menyimpan langganan.

- Untuk perpanjangan manual, konfirmasikan pembayaran setelah Anda membayar. Aureus menghitung jatuh tempo berikutnya dari hari ini atau tanggal jatuh tempo, mana yang lebih akhir.
- Untuk perpanjangan otomatis, Aureus mencatat tagihan yang sudah jatuh tempo saat memeriksa jadwal. Pemeriksaan ulang tidak menggandakan tagihan. Langganan gratis tetap maju tanpa transaksi Rp0. Jika lebih dari 1.000 siklus tertunggak, periksa tanggal dan siklusnya. Aureus tidak mencatat sebagian tagihan.
- Jika Anda menjeda langganan otomatis lalu mengaktifkannya kembali, Aureus melewati siklus selama jeda. Riwayat pembayaran tetap tersimpan setelah Anda menghapus langganan.

Di **Pengaturan > Pengingat langganan**, aktifkan **Ingatkan 2 hari sebelumnya** untuk menerima pengingat pukul 09.00 waktu setempat. Jadwal khusus menggantikan waktu tersebut untuk langganan yang dipilih. Di editor pengingat, periksa ikon dan jumlah langganan di **Pilih langganan**. Geser penggaris waktu atau ketuk **Waktu** untuk memilih jam dan menit. Android 13 atau lebih baru memerlukan izin notifikasi. Android dapat menunda pengiriman. Isi notifikasi bisa terlihat di layar terkunci.

## Suara dan pembaruan

Gunakan **Pengaturan > Efek suara** untuk mengatur bunyi di aplikasi. Jika tidak terdengar, periksa volume media perangkat. Anda juga bisa mematikan **Animasi awan**.

Jika **Periksa otomatis** aktif, Aureus memeriksa versi terbaru di GitHub setiap kali Anda membuka aplikasi. Aureus tidak mengirim data keuangan ke GitHub. Jika ada pembaruan, pemberitahuan di aplikasi menampilkan versi dan ukuran unduhan. Ketuk **Unduh sekarang** untuk mulai mengunduh atau **Nanti** untuk menunda sampai Anda membuka Aureus lagi. Android meminta konfirmasi sebelum memasang APK.

Aureus tidak menjadwalkan pemeriksaan pembaruan di latar belakang. Anda tidak perlu memberi izin notifikasi. Di **Pengaturan > Pembaruan**, Anda bisa memeriksa versi secara manual atau mematikan **Periksa otomatis**.
