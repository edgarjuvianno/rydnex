# Security Policy

## Supported Versions

| App / Component | Supported Versions |
| :--- | :--- |
| **RYDNEX** (`id.moto.nav`, `rooted` & `noroot`) | `3.0.x` |
| **RYDNEX LINK** (`id.moto.link`) | `1.12.x` |

---

## Reporting a Vulnerability

If you discover a security or privacy vulnerability in RYDNEX or RYDNEX LINK, please report it privately before opening a public issue:

- **GitHub Security Advisories:** [Report a vulnerability](https://github.com/edgarjuvianno/rydnex/security/advisories/new)
- **Email:** `edgarjuvianno2@gmail.com`

---

## Verifying Official Releases

Official APKs are distributed only through **[GitHub Releases](https://github.com/edgarjuvianno/rydnex/releases)** and are signed with the official RYDNEX release key:

```text
SHA-256: 07:BC:31:72:29:95:24:F9:AB:95:A2:24:51:C8:4B:A2:95:1D:41:FC:DE:7E:C3:A4:A8:78:BF:4D:0C:01:CE:8D
```

### 1. SLSA Build Provenance Attestation
Every release APK built by GitHub Actions includes a verifiable SLSA build provenance attestation:
```bash
gh attestation verify <apk-filename>.apk -R edgarjuvianno/rydnex
```
You can also browse all public attestations at **[edgarjuvianno/rydnex/attestations](https://github.com/edgarjuvianno/rydnex/attestations)**.

### 2. Automated Public Audits
- **Exodus Privacy (`exodus-standalone`):** Every release APK is scanned publicly in [Exodus Privacy Audit](https://github.com/edgarjuvianno/rydnex/actions/workflows/privacy-audit.yml) to verify **0 embedded trackers** and matching `SHA256SUMS`.
- **VirusTotal:** Every release APK is scanned in [VirusTotal Antivirus Scan](https://github.com/edgarjuvianno/rydnex/actions/workflows/virustotal-scan.yml) with per-APK SHA-256 links.
- **OpenSSF Scorecard:** Repository supply-chain posture is continuously evaluated by [OpenSSF Scorecard](https://github.com/edgarjuvianno/rydnex/actions/workflows/scorecard.yml).
