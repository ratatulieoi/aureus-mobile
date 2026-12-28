# Aureus

Aureus adalah aplikasi Android untuk mencatat keuangan pribadi dalam rupiah. Anda bisa mencatat transaksi, mengatur anggaran, dan memantau tagihan tanpa akun atau koneksi internet. Aureus mendukung Android 7.0 atau lebih baru.

[Unduh APK rilis](https://github.com/ratatulieoi/aureus-mobile/releases/latest/download/aureus.apk) · [Panduan penggunaan](behavior.md) · [Panduan pengembangan](PROJECT.md)

## Mulai menggunakan Aureus

1. Unduh dan pasang `aureus.apk` dari tautan rilis di atas.
2. Ketuk **Pilih folder**. Pilih folder pribadi dan beri Aureus akses.
3. Di Beranda, ketuk **Pengeluaran**, pilih kategori, lalu masukkan nominal. Ketuk **Simpan**.

Aureus dimulai dengan satu akun **Tunai** bersaldo Rp0. Untuk menambah akun atau mengisi saldo awal, buka **Pengaturan > Akun**.

## Menyimpan data

Aureus memperbarui dua berkas di folder yang Anda pilih:

- `Data.aureus` berisi data untuk pemulihan. Setelah memasang ulang aplikasi, ketuk **Pulihkan data** dan pilih `Data.aureus`. Setelah itu, pilih folder untuk menyimpan perubahan.
- `Transaksi.csv` berisi transaksi semua bulan untuk dibuka di aplikasi lembar kerja. Anda tidak bisa memulihkan data dari CSV.

Kedua berkas tidak terenkripsi. Simpan salinan di tempat aman untuk melindungi data jika perangkat hilang atau rusak.

Jika Anda memilih **Lanjut tanpa folder**, catatan hanya tersimpan di aplikasi. Menghapus aplikasi atau datanya akan menghapus catatan tersebut. Untuk menyimpan data di folder, buka **Pengaturan > Penyimpanan lokal > Pilih folder**.
