# org.nsoft.procure.survey (iDempiere 13)

Rencana Kerja → Survey → FPB (M_Requisition) → Approval → PO.

## Build dan instalasi
Letakkan folder ini sejajar dengan folder `idempiere` (source release-13 yang sudah di-`mvn install`), lalu:

    mvn verify

1. Install dan start `target/org.nsoft.procure.survey-13.0.0-SNAPSHOT.jar` (Felix console).
   2Pack otomatis memasang proses dan menu **NSP Setup**.
2. Login **System Administrator** → Cache Reset → jalankan **NSP Setup**.
3. **Role Access Update**, logout, login ke tenant.

NSP Setup aman diulang. Jalankan lagi setelah menambah tenant.

## Konfigurasi tenant
- **Departemen** = `C_Activity`. Buat Activity Mekanik, Maintenance, Elektrik.
- **Approval:** isi `Supervisor` di window User. Di window Role, isi *Approval Amount* (> 0, sesuai currency)
  hanya pada role atasan yang berwenang, dan matikan *Approve own Documents* pada role staff.
  Approver adalah atasan pertama yang rolenya punya Approval Amount.
  Catatan: Approval Amount juga dipakai approval dokumen lain (misalnya PO), jadi periksa dampaknya.
- SysConfig `NSP_APPROVAL_AMT` (default 1): nilai nominal Rencana Kerja/Survey. Naikkan bila harus
  naik ke level yang batas approval-nya lebih tinggi.
- **Price List pembelian:** produk hasil survey harus ada di price list (harga boleh 0), atau Document Type PO
  diset *No Price List Check*. Ini aturan bawaan saat FPB dijadikan PO.

## Alur pakai
1. **Rencana Kerja:** isi tab Ruang Lingkup (identifikasi awal, wajib), lalu isi kebutuhan di tab Material & Sparepart dan Tools (tombol *Ambil Tools* mengambil dari window *Template Tools*) (Qty = Stok + Beli), Complete, atasan approve.
2. **Survey:** *Ambil dari Rencana Kerja* → isi produk/charge → tab Penawaran (satu *Selected*)
   → *Konfirmasi Item* (login wakil departemen atau pemohon) → *Buat Jalur* bila perlu → Complete.
3. *Generate FPB* (FPB berstatus Draft) → Complete lewat workflow FPB yang sudah ada → buat PO.

Porsi **Qty Stok** dikeluarkan manual lewat Internal Use.

## Keputusan yang diambil (blueprint belum menetapkan)
| Topik | Pilihan |
| --- | --- |
| Departemen | C_Activity |
| Generate FPB | Hanya dari Survey Completed; semua item harus siap sebelum Complete |
| Jasa | Didukung sebagai Charge |
| UoM item berproduk | Wajib UoM dasar produk (proses FPB→PO tidak mengonversi) |
| Pendaftaran produk baru, masa berlaku harga, toleransi harga | Belum dibatasi |

## Evaluasi
Setelah Completed, isi *Status Hasil*, *Realisasi / Penyebab*, dan *Tindak Lanjut* di tab Ruang Lingkup, lalu **Close**.
Laporan (dibuat oleh NSP Setup, PostgreSQL): menu *Rencana vs Realisasi* dan *Pembelian di Luar RK*.
Jalankan ulang NSP Setup bila kolom `C_OrderLine.M_RequisitionLine_ID` baru ditambahkan.

## Harga survey
- FPB: PriceActual diisi dari penawaran terpilih; bila qty FPB diubah, harga survey dipasang kembali.
- PO dari proses *Create PO from Requisition*: proses bawaan memakai harga price list untuk produk,
  plugin menggantinya dengan harga survey.
- Jalur lain (input/REST dari React) memakai harga yang dikirim pemanggil.

## Belum termasuk
Layar React (tahap 5) dan tombol Request Kendaraan otomatis. Field *Request Kendaraan* memakai
`S_ResourceAssignment` yang dipilih manual.

## Uji wajib di server
- [ ] NSP Setup dua kali tanpa error
- [ ] Approval Rencana Kerja naik ke atasan yang benar (bukan auto-approve)
- [ ] Nomor `RK/MEK/yyMM/0001` reset tiap bulan
- [ ] Harga sama di Survey, FPB, dan PO
- [ ] Void FPB membuka kembali item survey
- [ ] Penawaran bukan termurah menolak tanpa alasan
