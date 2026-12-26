---
name: jstack-impl
description: >-
  Delegates implementation (from `.jstack/{judul-issue}/plan.md` and `task.md`) or post-review
  remediation (from `.jstack/{judul-issue}/code-review-report.md` and/or
  `security-review-report.md`) to `code-writer`, and immediately triggers parallel static code
  and security reviews via `code-reviewer` and `security-reviewer` once `./gradlew test` passes.
  Activate when the user invokes `/jstack-impl` or asks to execute a `.jstack` plan or apply
  reviewer recommendations followed by immediate review.
---

# `/jstack-impl` — Delegasi Implementasi / Perbaikan Review & Review Otomatis

Skill ini mendelegasikan eksekusi kode kepada **`code-writer`** (baik berdasarkan `.jstack/{judul-issue}/plan.md` & `task.md` maupun berdasarkan rekomendasi dari laporan reviewer), lalu **secara otomatis langsung menjalankan review paralel** dengan **`code-reviewer`** dan **`security-reviewer`** begitu `./gradlew test` lulus (hijau).

---

## 1. Aturan Delegasi Wajib & Model Routing

1. **Dilarang Mengedit Source Code atau Melakukan Review Secara Langsung**:
   - **JANGAN** membuat atau mengedit `src/main/...` maupun `src/test/...` sendiri — selalu delegasikan implementasi dan verifikasi `./gradlew test` ke **`code-writer`**.
   - **JANGAN** melakukan static code review atau security audit sendiri — selalu delegasikan secara paralel ke **`code-reviewer`** dan **`security-reviewer`**.
2. **Model Routing Wajib (`AGENTS.md` Section 10)**:
   Saat memanggil `invoke_subagent`, **SELALU** sertakan parameter `Model` secara eksplisit (kecuali user secara eksplisit meminta model lain):

   | Subagent (`TypeName`) | Required `Model` | `Role` |
   |---|---|---|
   | `code-writer` | `Gemini Helium (Low)` | `Kotlin Code Writer` |
   | `code-reviewer` | `Gemini Neon (High)` | `Static Code Reviewer` |
   | `security-reviewer` | `Gemini Neon (High)` | `Static Security Reviewer` |

3. **Gunakan Ulang Subagent (`send_message`)**:
   - Jika `code-writer`, `code-reviewer`, atau `security-reviewer` sudah pernah di-invoke dalam percakapan ini, gunakan `send_message` ke `conversationId` masing-masing alih-alih membuat subagent duplikat baru.

---

## 2. Alur Kerja

### Step 1: Resolusi `.jstack/{judul-issue}/` & Mode Eksekusi
1. Tentukan `{judul-issue}` dari input user (slug atau path file).
   - Jika user tidak menyebutkan slug, periksa isi folder `.jstack/`: jika hanya ada satu issue aktif yang jelas, gunakan issue tersebut; jika ada beberapa dan ambigu, tampilkan daftarnya dan tanyakan kepada user.
2. Periksa artefak di dalam `.jstack/{judul-issue}/` (`plan.md`, `task.md`, `open-questions.md`, `code-review-report.md`, `security-review-report.md`), lalu tentukan mode eksekusi:
   - **Mode A — Implementasi / Resume dari Plan (`plan.md` & `task.md`)**:
     - Pastikan `plan.md` dan `task.md` tersedia. Jika belum ada, **BERHENTI** dan sarankan user menjalankan `/jstack-plan` terlebih dahulu.
     - Periksa status di `task.md` (`Not Started` / `In Progress` / `Paused`) agar `code-writer` melanjutkan langsung dari checkbox `- [ ]` pertama yang belum selesai.
   - **Mode B — Perbaikan Rekomendasi Reviewer (`code-review-report.md` dan/atau `security-review-report.md`)**:
     - Dipilih saat user meminta perbaikan berdasarkan rekomendasi reviewer (semua temuan, severity tertentu seperti `Critical`/`Warning`, ID temuan tertentu seperti `CRIT-01`/`SEC-CRIT-01`, atau catatan review langsung dari user).
     - Baca file laporan yang relevan menggunakan `read_file` terlebih dahulu agar ID temuan, lokasi file, dan ruang lingkup perbaikan diteruskan secara akurat ke `code-writer`.
   - Jika user meminta penyelesaian sisa task plan sekaligus perbaikan temuan review, sertakan kedua cakupan tersebut secara eksplisit.

### Step 2: Delegasi Eksekusi ke `code-writer`
Panggil **`code-writer`** via `invoke_subagent` (`TypeName: "code-writer"`, `Model: "Gemini Helium (Low)"`, `Role: "Kotlin Code Writer"`) atau `send_message` bila melanjutkan `code-writer` aktif:

- **Untuk Mode A (Plan)**:
  - Sertakan path pasti `.jstack/{judul-issue}/plan.md` dan `.jstack/{judul-issue}/task.md` (serta batasan fase jika diminta user).
  - Instruksikan untuk mengerjakan secara berurutan (bottom-up sesuai Clean Architecture), menghormati checkbox `- [x]` yang sudah selesai (mode resume), memperbarui `task.md` secara langsung (`Status`, checkbox, `Last Completed Task`, `Next Task`, `Execution & Resume Notes`), menjalankan `./gradlew test` hingga hijau, serta melaporkan daftar lengkap file yang dibuat/dimodifikasi dan hasil test.
- **Untuk Mode B (Rekomendasi Reviewer)**:
  - Sertakan path pasti `.jstack/{judul-issue}/code-review-report.md` dan/atau `.jstack/{judul-issue}/security-review-report.md` (beserta `plan.md` & `task.md` sebagai konteks jika ada).
  - Sertakan daftar eksplisit ID temuan/severity/rekomendasi yang wajib diperbaiki.
  - Instruksikan untuk menerapkan perbaikan sesuai Clean Architecture dan invarian keamanan, menambah/memperbarui unit test terkait perbaikan, mencatat ringkasan remediasi di `task.md` (`## Execution & Resume Notes` bila ada), menjalankan `./gradlew test` hingga hijau, serta melaporkan daftar lengkap file yang dibuat/dimodifikasi, daftar ID temuan yang diselesaikan, dan hasil test.

Tunggu notifikasi selesai dari `code-writer` secara reaktif (jangan melakukan polling).

### Step 3: Gate Check Sebelum Review Otomatis
Periksa laporan `code-writer` dan status `.jstack/{judul-issue}/task.md`:
- Jika berstatus `Paused`, menemui blocker, atau `./gradlew test` gagal: **BERHENTI**, laporkan kendala secara transparan ke user beserta link file terkait, dan **JANGAN** jalankan review dulu.
- Jika implementasi/perbaikan selesai dan `./gradlew test` lulus (hijau): catat daftar lengkap file yang dibuat/dimodifikasi lalu **LANGSUNG lanjut ke Step 4 tanpa menunggu prompt tambahan dari user**.

### Step 4: Review Paralel Otomatis (`code-reviewer` & `security-reviewer`)
Panggil **keduanya secara paralel dalam satu giliran** (`invoke_subagent`, atau `send_message` bila melanjutkan reviewer aktif):

1. **`code-reviewer`**:
   - `TypeName`: `"code-reviewer"`, `Model`: `"Gemini Neon (High)"`, `Role`: `"Static Code Reviewer"`.
   - Prompt memuat: konteks issue, path `.jstack/{judul-issue}/plan.md` (jika ada), daftar lengkap file yang dibuat/dimodifikasi + instruksi cek `git diff`, referensi `.jstack/{judul-issue}/code-review-report.md` sebelumnya jika ini adalah re-review pasca-perbaikan (untuk memverifikasi temuan yang sudah ditutup dan mengecek regresi), path output wajib `.jstack/{judul-issue}/code-review-report.md`, serta pengingat cakupan static code review saja (tanpa build/test dan tanpa audit keamanan).
2. **`security-reviewer`**:
   - `TypeName`: `"security-reviewer"`, `Model`: `"Gemini Neon (High)"`, `Role`: `"Static Security Reviewer"`.
   - Prompt memuat: konteks issue, path `.jstack/{judul-issue}/plan.md` (jika ada), daftar lengkap file yang dibuat/dimodifikasi + instruksi cek `git diff`, referensi `.jstack/{judul-issue}/security-review-report.md` sebelumnya jika ini adalah re-review pasca-perbaikan (untuk memverifikasi temuan keamanan yang sudah ditutup dan mengecek regresi), path output wajib `.jstack/{judul-issue}/security-review-report.md`, serta pengingat cakupan static security audit OWASP/CWE saja (tanpa build/test).

Tunggu hingga **kedua** reviewer selesai mengirimkan laporan.

### Step 5: Konsolidasi Laporan Akhir & Tindak Lanjut
1. Baca `.jstack/{judul-issue}/code-review-report.md` dan `.jstack/{judul-issue}/security-review-report.md` menggunakan `read_file`.
2. Sajikan ringkasan konsolidasi kepada user:
   - **Status Implementasi / Perbaikan & Test**: ringkasan perubahan dari `code-writer`, status `task.md`, dan hasil `./gradlew test`.
   - **Hasil Code Review (`code-reviewer`)**: Verdict + jumlah temuan (`Critical` / `Warning` / `Low Priority`) + poin penting + link `file:///` ke `.jstack/{judul-issue}/code-review-report.md`.
   - **Hasil Security Review (`security-reviewer`)**: Verdict + jumlah temuan (`Critical` / `Warning` / `Low Priority`) + poin penting + link `file:///` ke `.jstack/{judul-issue}/security-review-report.md`.
   - **Indeks Artefak**: link `file:///` untuk seluruh file Markdown di `.jstack/{judul-issue}/`.
3. Jika masih terdapat temuan **Critical** atau **Warning**, soroti temuan tersebut dan informasikan bahwa user dapat menjalankan **`/jstack-impl`** kembali (menyebutkan temuan/severity yang ingin diperbaiki) untuk siklus perbaikan + re-review otomatis berikutnya.
