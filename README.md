# AYA Launcher

Android TV / Google TV / Fire TV için küçük, hızlı, reklamsız launcher.
Saf Java · sıfır bağımlılık · XML layout yok · telemetri yok · hedef APK ≈ 100–150 KB.

## Özellikler
- **Ana ekran:** Ortalanmış favori afişleri (Ayarlar'dan düzen seçilir: Kaydırmalı = orijinal tek satır, sınırsız kart / 1 satır = 6 kart / 2 satır = 12 / 3 satır = 18, satırda 6 kart; fazla favoriler gizlenir, silinmez), üst çubukta TV girişleri (HDMI/AV) düğmesi (açılır liste), son seçili favori kartı hatırlama, isteğe bağlı "Favoriler" başlığı
- **Uygulamalar:** Aşağı bas ya da ⊞ düğmesi; afiş karolu ızgara (A–Z)
- **Net & büyük simgeler:** Simgeler yüksek çözünürlükte (supersample) çizilip hedefe küçülterek render edilir; odak büyütmesinde bile net kalır. Simge çözülemezse ilk harfli modern yedek görünür, kart asla simsiz kalmaz
- **Yumuşak kaydırma:** Favoriler satırı ve çekmece ızgarası odaktaki kartı yavaşlayan eğriyle yumuşakça takip eder
- **Uzun bas (OK):** Aç · Taşı (Favoriler'de ◀ ▶, birden çok satırsa ▲ ▼ de, Tüm uygulamalar'da ◀ ▶ ▲ ▼) · Favoriye ekle/çıkar · Gizle · Uygulama bilgisi · Kaldır
- **Menü tuşu:** ayarları açar
- **Duvar kağıdı:** 6 yerleşik gradyan (0 bayt görsel), sistem duvar kağıdı, tek fotoğraf, klasörden slayt gösterisi (30 sn – 5 dk), internet kaynağı (Reddit, GitHub deposu, Google Fotoğraflar paylaşılan albümü, görsel adresi), karartma ve bulanıklık, döngü ve geçiş animasyonu seçenekleri
- **Üst çubuk:** Arka plan çerçevesi aç/kapat, odaklanana kadar soluk/gizli tutma; Ayarlar düğmesi her zaman erişilebilir ve gizlenemez
- **Otomatik başlatma:** İsteğe bağlı cihaz açılışında başlatma ve 0/5/10/30 saniye gecikme seçenekleri
- **Vurgu rengi:** 6 renk; üst çubukta seçili simge, odak halkaları ve anahtarlar vurgu rengiyle uyumlu
- **Saat:** saat+tarih / yalnızca saat / kapalı; saat biçimi sistemden (otomatik); dakikalık yayın, sıfır polling
- **Ağ simgesi:** Wi-Fi / Ethernet / çevrimdışı (canlı)
- **Boşta arayüzü gizle:** yalnızca saat kalır, duvar kağıdı tam ekran
- **Diller:** English, Türkçe
- **Gizli:** Üstteki ayarlar simgesindeyken ▲ tuşuna art arda 3 kez bas → ekranı kaplayan konfeti

## Derleme
Gereksinim: JDK 17+, Android SDK (platform 36).

```bash
gradle wrapper --gradle-version 8.14.3   # bir kez
./gradlew :app:assembleRelease
# çıktı: app/build/outputs/apk/release/app-release.apk
```
Ya da repoyu GitHub'a it: `.github/workflows/build.yml` APK'yı otomatik üretir (Actions → Artifacts).
Her derlemede APK ayrıca `APK/AYALauncher-debug.apk` (release için `...-release.apk`) olarak kopyalanır; yol Build penceresinde `APK: ...` satırında yazar.
Release derlemesi kolay kurulum için debug anahtarıyla imzalanır; yayın için kendi keystore'unu tanımla.

## Otomatik güncelleme (GitHub)
Uygulama, [GitHub sürümlerini](https://github.com/ayakbalaya68/AYALauncher/releases) en çok 6 saatte bir denetler. Yeni sürüm varsa kısa bir bildirim çıkar ve dişli düğmede nokta görünür; **Ayarlar → Güncelleme** satırı sürümü indirip Android'in kurulum onayını açar. İlk seferde Android "bilinmeyen uygulamaları yükleme" iznini ister. Ayarlarınız korunur.

Yeni sürüm yayınlamak: `app/build.gradle.kts` içinde `versionCode`'u artır ve `versionName`'i değiştir, sonra `./scripts/release.sh`. APK bu Mac'in debug anahtarıyla imzalanır; Android farklı anahtarla imzalanmış güncellemeyi reddettiği için sürümleri hep aynı bilgisayardan yayınla.

## Varsayılan launcher yapma
Ayarlar → **Ana başlatıcı**: Android'in sistem ana ekran ayarını açar; varsayılan başlatıcı cihazın kendi ayarlarından seçilir (Android bir uygulamanın kendini sessizce varsayılan yapmasına izin vermez).

Bu launcher Erişilebilirlik servisiyle HOME tuşunu ele geçirmez. *Launcher Manager* veya *Button Mapper* ile Home tuşunu AYA Launcher'ya yönlendir.

## Neden küçük / hızlı?
- AndroidX, Kotlin, RecyclerView, Material yok; her karo tek bir elle çizilen `View`
- Soğuk açılışta uygulama listesi önbellekten anında çizilir, gerçek tarama arka planda yapılır
- Simgeler arka plan havuzunda üretilir, LRU bellek önbelleğinde tutulur (disk önbelleği yok)
- Duvar kağıdı `HARDWARE` bitmap ile (Java heap'i tüketmez), gradyanlar tamamen prosedürel
- Paket/saat/ağ dinleyicileri yalnızca ekran öndeyken aktif
- R8 + kaynak küçültme

## Bilinen sınırlar
- Dosya seçici (yedek, fotoğraf) bazı TV yazılımlarında yoktur; bu durumda uyarı gösterilir
- Hava durumu gibi ağ gerektiren bileşenler gizlilik/boyut nedeniyle bilerek eklenmedi. Ağa yalnızca duvar kağıdı için "İnternetten" seçeneğinde ve GitHub'dan güncelleme denetiminde çıkılır (yalnızca https, telemetri yok)

## Teşekkür
Üst çubuk görünümü ve GitHub güncelleyicisi [Matinee](https://github.com/jarvis322/Matinee) (MIT, © 2026 Yiğit Can Polat) projesinden uyarlanmıştır.

Logoyu değiştirmek: saydam zeminli yeni logoyla `python3 scripts/logo.py <logo.icns|logo.png>` çalıştır (Pillow gerekir: `python3 -m pip install --user pillow`). Uyarlanabilir simge, Android 13+ temalı simge ve yazısız TV bannerı tek seferde yeniden üretilir; logo görünen kareye oranı korunarak en büyük haliyle sığar, kalan boşluklar siyah olur.
