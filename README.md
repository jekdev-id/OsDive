# OsDive

**OsDive adalah asisten AI lintas platform untuk Android dan semua OS utama — Android, iOS, Linux, macOS, dan Windows.**

OsDive dirancang agar dapat digunakan di berbagai sistem operasi dengan model AI pilihan pengguna sendiri. OsDive tidak menyediakan kunci API bersama: setiap pengguna membawa kuncinya sendiri (**BYO key — Bring Your Own Key**) untuk provider yang dipilihnya.

## Platform

- **Android**
- **iOS**
- **Linux**
- **macOS**
- **Windows**

## Provider BYO Key

Gunakan API key milik Anda sendiri untuk salah satu provider berikut:

| Provider | Keterangan |
| --- | --- |
| **DeepSeek** | Model DeepSeek |
| **OpenAI / Codex** | Model OpenAI dan Codex |
| **OpenCode** | Provider OpenCode |
| **OpenRouter** | Berbagai model melalui OpenRouter |
| **Claude** | Model Claude dari Anthropic |
| **Gemini** | Model Gemini dari Google |
| **Qwen** | Model Qwen dari Alibaba |
| **Ollama** | Model lokal yang dijalankan melalui Ollama |

## Cara Menggunakan BYO Key

1. Buat API key di provider pilihan Anda, atau siapkan model lokal melalui Ollama.
2. Masukkan API key tersebut ke konfigurasi OsDive di perangkat Anda.
3. Pilih provider dan model yang ingin digunakan.

> Jangan membagikan API key Anda kepada orang lain dan jangan meng-commit API key ke repositori. Biaya penggunaan provider, bila ada, menjadi tanggung jawab pemilik API key sesuai ketentuan provider masing-masing.

## Prinsip

- **Lintas platform:** satu pengalaman OsDive untuk Android dan semua OS utama.
- **BYO key:** pengguna bebas memilih provider dan menggunakan kuncinya sendiri.
- **Model lokal:** Ollama memungkinkan model dijalankan di perangkat sendiri.
- **Pilihan model fleksibel:** ganti provider atau model sesuai kebutuhan.

## Status

OsDive sedang dikembangkan sebagai proyek lintas platform. Ketersediaan fitur dan rilis untuk setiap sistem operasi mengikuti perkembangan pengembangan dan halaman rilis repositori ini.

## Asal Proyek

OsDive dikembangkan dari proyek [DeskDive](https://github.com/lymvista/DeskDive), dengan arah pengembangan menuju dukungan Android dan semua OS utama serta provider BYO key di atas.

## Lisensi

Proyek ini tersedia di bawah lisensi MIT atau Apache-2.0, sesuai berkas `LICENSE-MIT` dan `LICENSE-APACHE` di repositori ini.
