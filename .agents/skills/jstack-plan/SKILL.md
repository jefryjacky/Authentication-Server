---
name: jstack-plan
description: >-
  Delegates feature, bug-fix, refactoring, or ticket planning to the `planner` subagent,
  managing `.jstack/{judul-issue}/open-questions.md`, `plan.md`, and `task.md`, including
  open-question clarification loops and plan revisions. Activate when the user invokes
  `/jstack-plan` or asks to plan or revise a task using the `.jstack` planner workflow.
---

# `/jstack-plan` — Delegasi Planning ke `planner`

Skill ini mendelegasikan seluruh analisis requirement, identifikasi ambiguitas, serta pembuatan dan revisi blueprint teknis (`.jstack/{judul-issue}/`) kepada subagent **`planner`**.

---

## 1. Aturan Delegasi Wajib

1. **Dilarang Menulis Artefak Planning Secara Langsung**:
   - **JANGAN** membuat atau mengedit `.jstack/{judul-issue}/open-questions.md`, `plan.md`, atau `task.md` sendiri — selalu delegasikan ke **`planner`**.
2. **Dilarang Mengubah Source Code atau Memanggil `code-writer`**:
   - `/jstack-plan` berhenti pada tahap planning. Implementasi kode dijalankan secara terpisah melalui **`/jstack-impl`** setelah user menyetujui `plan.md`.
3. **Model Routing Wajib (`AGENTS.md` Section 10)**:
   Saat memanggil `invoke_subagent`, **SELALU** gunakan parameter eksplisit berikut (kecuali user secara eksplisit meminta model lain):
   - `TypeName`: `"planner"`
   - `Model`: `"Gemini Neon (High)"`
   - `Role`: `"Implementation Planner"`
4. **Gunakan Ulang Subagent (`send_message`)**:
   - Jika `planner` sudah pernah di-invoke dalam percakapan ini, kirim jawaban `open-questions.md` atau feedback revisi ke `conversationId` `planner` tersebut menggunakan `send_message` alih-alih membuat subagent duplikat baru.

---

## 2. Alur Kerja

### Step 1: Intake Requirement / Ticket / Konteks Revisi
1. Identifikasi jenis input dari user:
   - **Teks langsung**: deskripsi fitur, laporan bug, stack trace, catatan refactor, jawaban atas `open-questions.md`, atau permintaan revisi `plan.md`.
   - **Link ticket / URL** (misalnya GitHub Issue/PR, Jira, Linear, GitLab, Notion):
     - Ambil isi ticket menggunakan tool yang sah (MCP tool terkait, CLI read-only seperti `gh issue view <url>`, atau `search_web` untuk link publik).
     - **Jangan pernah** mencoba melewati autentikasi, paywall, atau CAPTCHA. Jika ticket tidak dapat diakses, sampaikan kendalanya dan minta user menempelkan detail ticket sebelum melanjutkan.
2. Tentukan slug lowercase kebab-case `{judul-issue}` yang konsisten (misalnya `fix-otp-expiry-check`, `auth-42-rate-limit-login`). Jika user menyebut folder/slug yang sudah ada di `.jstack/`, gunakan ulang slug tersebut.
3. Periksa apakah `.jstack/{judul-issue}/` sudah memiliki artefak (`open-questions.md`, `plan.md`, `task.md`) agar konteks resume/revisi akurat.

### Step 2: Delegasi ke `planner`
Panggil **`planner`** melalui `invoke_subagent` (atau `send_message` bila melanjutkan `planner` aktif) dengan prompt yang memuat:
- Ringkasan lengkap requirement, bug report, isi ticket (beserta link referensi jika ada), jawaban user atas `open-questions.md`, atau catatan revisi.
- Direktori target wajib: `.jstack/{judul-issue}/`.
- Pengingat aturan `planner`:
  - Inspeksi codebase secara *read-only* tanpa mengubah source code.
  - *Zero assumptions*: jika ada ambiguitas apa pun, tulis `.jstack/{judul-issue}/open-questions.md` terlebih dahulu dan berhenti sebelum membuat `plan.md` & `task.md`.
  - Jika seluruh requirement sudah jelas (dan semua open question terjawab), hasilkan **keduanya**: `.jstack/{judul-issue}/plan.md` dan `.jstack/{judul-issue}/task.md` dengan Task ID yang sinkron (`T-1.1`, `T-1.2`, ...).
  - Batas cakupan plan: berhenti pada penulisan unit test (tanpa task eksekusi build/test atau review).

Tunggu notifikasi selesai dari `planner` secara reaktif (jangan melakukan polling).

### Step 3: Evaluasi Output `planner` & Laporan ke User
- **Cabang A — `planner` menghasilkan `.jstack/{judul-issue}/open-questions.md`**:
  1. Baca `.jstack/{judul-issue}/open-questions.md` menggunakan `read_file`.
  2. Tampilkan seluruh pertanyaan beserta opsi-opsi yang ditawarkan secara ringkas dan jelas kepada user, sertakan link `file:///` ke `open-questions.md`.
  3. **BERHENTI** dan tunggu jawaban user (jangan pernah mengasumsikan jawaban atas nama user).
  4. Setelah user menjawab, teruskan seluruh jawaban tersebut kembali ke **`planner`** via `send_message` (atau `invoke_subagent` bila belum ada `planner` aktif) untuk menyelesaikan `plan.md` & `task.md`. Ulangi jika masih ada pertanyaan lanjutan.

- **Cabang B — `planner` menghasilkan/memperbarui `.jstack/{judul-issue}/plan.md` & `.jstack/{judul-issue}/task.md`**:
  1. Baca kedua file menggunakan `read_file` untuk memastikan kelengkapan dan kesesuaian batas cakupan.
  2. Sajikan ringkasan eksekutif (perubahan arsitektur, file terdampak, fase implementasi, cakupan unit test, dan risiko utama) beserta link `file:///` ke `plan.md` dan `task.md`.
  3. **BERHENTI** dan tawarkan langkah berikutnya kepada user: berikan catatan revisi jika plan perlu diperbarui, atau jalankan **`/jstack-impl`** untuk mulai implementasi dengan `code-writer` dan review otomatis.
