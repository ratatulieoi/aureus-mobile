# Aureus

Aureus adalah aplikasi Android untuk mencatat keuangan pribadi dalam rupiah. Anda bisa mencatat transaksi, mengatur anggaran, dan memantau tagihan tanpa akun atau koneksi internet. Aureus mendukung Android 7.0 atau lebih baru.

[Unduh APK rilis](https://github.com/ratatulieoi/aureus-mobile/releases/latest/download/aureus.apk) · [Panduan penggunaan](behavior.md) · [Panduan pengembangan](PROJECT.md)

## Mulai menggunakan Aureus

1. Unduh dan pasang `aureus.apk` dari tautan rilis di atas.
2. Buka Aureus dan pilih **Mulai baru**. Beri Aureus akses ke folder pribadi di perangkat Anda.
3. Di Beranda, ketuk **Pengeluaran**, pilih kategori, lalu masukkan nominal. Ketuk **Simpan**.

Aureus dimulai dengan satu akun **Tunai** bersaldo Rp0. Untuk menambah akun atau mengisi saldo awal, buka **Pengaturan > Akun**.

## Menyimpan data

Aureus memperbarui dua berkas di folder yang Anda pilih:

- `Data.aureus` berisi data untuk pemulihan. Setelah memasang ulang aplikasi, pilih **Buka data dari folder** dan pilih folder yang sama.
- `Transaksi.csv` berisi transaksi semua bulan untuk dibuka di aplikasi lembar kerja. Anda tidak bisa memulihkan data dari CSV.

Kedua berkas tidak terenkripsi. Simpan salinan di tempat aman untuk melindungi data jika perangkat hilang atau rusak.

Jika Anda memilih **Hanya di perangkat ini**, Android akan menghapus satu-satunya salinan saat Anda menghapus aplikasi atau data aplikasi. Untuk menghubungkan folder nanti, buka **Pengaturan > Penyimpanan lokal**.
