# 🩺 Aile Sağlık / Family Health

[![Android CI](https://github.com/pringless01/aile-saglik/actions/workflows/android-ci.yml/badge.svg)](https://github.com/pringless01/aile-saglik/actions/workflows/android-ci.yml)
[![Latest Release](https://img.shields.io/github/v/release/pringless01/aile-saglik?include_prereleases&label=APK%20Release&color=0B6E6E)](https://github.com/pringless01/aile-saglik/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Android-API%2024%2B-3DDC84?logo=android&logoColor=white)](https://github.com/pringless01/aile-saglik)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)](https://github.com/pringless01/aile-saglik)
[![Server Cost](https://img.shields.io/badge/Server%20Cost-%240%20Serverless-brightgreen)](https://github.com/pringless01/aile-saglik)

**Büyüklerimiz için fotoğraf ile otomatik tansiyon ve kan şekeri kaydeden, sunucusuz (0 TL maliyetli) ve uçtan uca şifreli açık kaynaklı aile sağlık takip uygulaması.**

*An open-source, serverless Android app for elderly parents and families to record blood pressure and blood glucose by taking a photo, synced over public Nostr relays with end-to-end encryption and instant notifications.*

📥 **[En Son Android APK'yı İndir / Download Latest APK →](https://github.com/pringless01/aile-saglik/releases)**

---

## Neden Aile Sağlık? / Why Family Health?

Büyüklerimiz her gün tansiyon ve kan şekeri ölçüyor; ancak bu değerleri akılda tutmak, deftere yazmak veya aile bireylerine tek tek haber vermek hem yorucu hem de hataya açık. **Aile Sağlık**, kar amacı gütmeyen ve **hiçbir merkezi sunucu maliyeti gerektirmeyen** açık kaynaklı bir çözüm sunar:

- **Otomatik Ekran Algılama & Fotoğrafsız Okuma (On-Device OCR):** Tansiyon veya şeker cihazının ekranını çerçeveye tutun; uygulama cihaz üzerinde tamamen çevrimdışı (CameraX + 7-Segment + ML Kit) olarak 2.5 sn kayan pencerede rakamları titreşime dayanıklı şekilde doğrulayıp deklanşöre basmadan otomatik okur.
- **Sunucusuz Açık Ağ Senkronizasyonu (0 TL):** Kendi sunucunuzu kurmanıza veya hesap açmanıza gerek yok. Veriler ücretsiz açık **Nostr Relay Ağı** üzerinden birden fazla düğüme yedekli olarak iletilir.
- **Uçtan Uca Gizlilik (AES-256-GCM + BIP-340):** Aile çemberi oluşturulduğunda üretilen 256-bit gizli anahtar yalnızca **QR kod** ile aile üyelerinin cihazlarına aktarılır. Açık ağdaki düğümler sağlık verilerini okuyamaz.
- **QR veya Davet Koduyla Eşleştirme:** Yakındaki aile üyeleri QR kodu tarayabilir. Uzaktaki üyeler, mesajla gönderilen tek kullanımlık davet kodunu uygulamaya yapıştırabilir. Kod 10 dakika geçerlidir ve eşleştirme sırasında davet ekranı açık kalmalıdır.
- **Çoklu Grup & Karşılıklı Paylaşım:** WhatsApp grupları gibi birden fazla aile grubu oluşturabilir; üyeler her grupta birbirinin ölçümlerini takip edip kendi ölçümlerini paylaşabilir.
- **Güncelleme Bildirimi (GitHub Releases):** Yeni sürümler uygulama içinden kontrol edilir; APK tarayıcı üzerinden GitHub'dan indirilir ve yerel veriler korunur.
- **Ölçüm Hatırlatıcısı:** Sabah/akşam seçilebilir saatlerde ölçüm hatırlatması; her gün ölçüm yapan bir aile üyesi akşam 20:00'ye kadar ölçmezse aileye "bugün ölçüm yapılmadı" bildirimi.
- **Anlık Bildirimler & Kritik Eşik Uyarıları:** Yeni ölçüm girildiğinde aile bireylerine anlık bildirim gider; kritik yüksek/düşük değerlerde yüksek öncelikli uyarı gösterilir.
- **4 Sekmeli Material 3 Arayüz:**
  - **Ölçüm (Kolay Mod):** Kişisel karşılama, yüksek kontrastlı gradyan `Tansiyon` ve `Kan Şekeri` kartları (`Kamerayla Oku` / `Elle Gir`).
  - **Takip:** Son ölçüm özet kartları, grup/kişi/tür filtreleri, tarihe göre gruplanmış zaman akışı ve renkli durum rozetleri (`Normal`, `Sınırda`, `Yüksek`, `Düşük`).
  - **Gruplar & Ayarlar:** QR ile katılma/davet penceresi, profil adı düzenleme, varsayılan açılış ekranı, kamerada otomatik çekim anahtarı ve uygulama güncelleme denetimi.
- **Çoklu Dil Desteği:** Türkçe ve İngilizce yerleşik destek (yeni diller kolayca eklenebilir).

---

## Mimari / Architecture

```mermaid
flowchart LR
    subgraph Measurer["Ölçüm Yapan Cihaz"]
        CAM["CameraX + LCD Kılavuzu"] --> PRE["LCD Kontrast Ön İşleme"]
        PRE --> ML["ML Kit OCR (Offline)"]
        ML --> PARSER["MeasurementOcrParser\n(SYS/DIA/PUL & mg/dL)"]
        PARSER --> DB1[("Room DB")]
        DB1 --> SYNC1["AES-256-GCM +\nNostr NIP-01 (secp256k1)"]
    end

    subgraph OpenNetwork["Açık Nostr Relay Ağı (0 TL)"]
        R1["relay.damus.io"]
        R2["nos.lol"]
        R3["relay.primal.net"]
        R4["relay.snort.social"]
    end

    subgraph Family["Aile Üyeleri (Çoklu Cihaz)"]
        SYNC2["NostrRelayPool +\nFamilySyncService / WorkManager"] --> DB2[("Room DB")]
        DB2 --> NOTIF["Anlık Bildirim &\nKritik Değer Uyarısı"]
    end

    SYNC1 <-->|WSS| R1
    SYNC1 <-->|WSS| R2
    SYNC1 <-->|WSS| R3
    SYNC1 <-->|WSS| R4
    R1 <-->|WSS| SYNC2
    R2 <-->|WSS| SYNC2
    R3 <-->|WSS| SYNC2
    R4 <-->|WSS| SYNC2
```

---

## Teknoloji Yığını / Tech Stack

- **Dil & Arayüz:** Kotlin, Jetpack Compose, Material 3, Navigation Compose
- **Kamera & On-Device OCR / QR:** CameraX (`camera-core`, `camera-view`, `camera-mlkit-vision`), Google ML Kit Text Recognition & Barcode Scanning, ZXing Core
- **Yerel Depolama (Offline-First):** Room, Jetpack DataStore
- **Sunucusuz Ağ & Kriptografi:** OkHttp WebSockets, `secp256k1-kmp` (BIP-340 Schnorr), AES-256-GCM (`javax.crypto`), Kotlinx Serialization
- **Arka Plan Senkronizasyonu:** Foreground Service (`dataSync`) + WorkManager

---

## Kurulum ve Geliştirme / Build & Run

```bash
# Birim testlerini çalıştır (OCR ayrıştırıcı, AES-GCM/QR, Nostr NIP-01, eşik değerlendirme)
./gradlew :app:testDebugUnitTest

# Debug APK derle
./gradlew :app:assembleDebug
```

> **Gereksinimler:** Android Studio (AGP 9.1+), JDK 17+, Android SDK 36 (`minSdk = 24`).

---

## Katkıda Bulunma / Contributing

Katkı rehberi için [CONTRIBUTING.md](CONTRIBUTING.md) dosyasına göz atabilir, [açık görevlerden (Issues)](https://github.com/pringless01/aile-saglik/issues) birini seçerek hemen başlayabilirsiniz!

---

## Gizlilik, Yayın ve Lisans / Privacy, Store & License

- **Gizlilik Politikası / Privacy Policy:** [PRIVACY_POLICY.md](PRIVACY_POLICY.md)
- **Google Play Yayın Rehberi & Mağaza Metinleri:** [store-listing/PLAY_STORE_LISTING.md](store-listing/PLAY_STORE_LISTING.md)
- **Sürüm / Release:** `v0.26.0` (`io.github.pringless01.ailesaglik`, imzalı APK — arm64 ~16 MB / armv7 ~12 MB, ölçüm hatırlatıcısı ve "bugün ölçüm yapılmadı" aile uyarısı)
- **Lisans / License:** Bu proje [MIT Lisansı](LICENSE) ile lisanslanmıştır (`Copyright © 2026 Musa Su`).

> **Tıbbi Uyarı / Medical Disclaimer:** Bu uygulama yalnızca kişisel/aile içi ölçüm kaydı ve takibi içindir; tıbbi tanı veya tedavi yerine geçmez.
