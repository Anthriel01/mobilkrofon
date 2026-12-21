# Mobilkrofon

Android 10 ve üstü ARM64 telefonlar için çevrimdışı Türkçe ses kayıt ve dikte uygulaması. İlk hedef POCO X6. Uygulamada internet izni yoktur. Kayıtlar uygulamanın özel alanında kalır. Uygulama kaldırılmadan önce önemli sesleri ve metinleri Arşiv üzerinden dışarı aktarın.

## Kullanım

- İlk açılışta mikrofonu kullanın. Kontrol ekranı için sağa kaydırın veya sağ alttaki oka dokunun. Sola kaydırmak sade moda döner. Arayüz, çıktı türleri ve uzantılar sonraki açılışlarda hatırlanır.
- Gelişmiş modda süre, duraklatma, işaretleme, arşiv, dönüştürme ve ayarlar bulunur. Altyazı satırına dokunmak da işaret ekler.
- Ayarlarda yalnız ses, yalnız metin veya ikisini birden seçin. Ses 16 kHz mono kaydedilir. MP3 64 kb/sn, Ogg Opus 32 kb/sn, M4A AAC 48 kb/sn (32 kHz çıkış) veya WAV PCM16 seçilebilir. Metin için TXT, SRT veya VTT seçilebilir. Altyazı zamanları tahminidir.
- Canlı altyazı son beş kelimeye kadar tek satır gösterir. Yalnız ses modunda açık altyazılar metin olarak arşivlenmez. Yalnız ses ve kapalı altyazı seçilirse model yüklenmez. Sözlük için her satıra bir düzeltme yazın, örneğin `poko=Poco`.
- Her yerde kullan için diğer uygulamaların üzerinde gösterme iznini açın. Balonu taşıyın, dokunarak kaydı başlatıp bitirin. Metin saklama açıksa balondan başlatılan kaydın metni sistem panosuna da kopyalanır. Hedef uygulamada yapıştırın. Boştayken uzun basarak veya bildirimden balonu kapatın.
- Bekleyen balon görünür bir ön plan hizmeti ve bildirim kullanır. Mikrofon dalga göründüğünde dinler. Model henüz hazır değilse ses kısa süreli bir bellekte bekletilir. Kayıt bitince mikrofon ve model bırakılır. Balon kapatıldığı sırada devam eden kayıt bildirimden bitirilebilir.
- Arşivde ad veya konuşma içinde arayın. Zaman işaretleri ve metin sesle birlikte kaydedilmişse ilgili bölüme atlayabilirsiniz. Kısaltılmış kopya uzun ve çok sessiz aralıklardan orta kısmı çıkarır. Sonucu kontrol edin.
- OGG veya Opus dosyalarını Dosyalar üzerinden seçin veya paylaş menüsünden gönderin. Android cihazın çözebildiği kaynak dosyalar ayrı kopyaya dönüştürülür. Başarısız kayıt sonrası ham PCM kaldıysa sonraki açılışta kurtarma önerilir.

## Yerel derleme

JDK 17 veya 21, Android SDK 36, NDK 28.2.13676358, CMake 3.22.1. SDK yolunu Android Studio üzerinden veya ANDROID_HOME ile belirtin. Windows PowerShell ile proje kökünde çalıştırın.

```powershell
.\scripts\fetch-stt.ps1
.\gradlew.bat --no-daemon --max-workers=2 :app:testDebugUnitTest :app:assembleDebug
```

Model ve Android AAR dosyaları repoya eklenmez. Betik sabitlenmiş kaynakları indirip SHA-256 doğrulaması yapar. İlk derleme bağımlılıkları ve LAME kaynağı için ağ gerekir. Üretilen APK cihazda ek model indirmeden çalışacak şekilde paketlenir.

## Bileşenler

- [Seda v0.2](https://huggingface.co/atasoglu/seda-v0.2) standart 66M INT8, c32, tek iş parçacığı, greedy arama, CC BY-SA 4.0. Ek dil modeli veya otomatik noktalama kullanılmıyor.
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 2.0.4, Apache 2.0. ONNX Runtime, MIT. Model bildirimleri ve kitaplık lisansları ayarlar ekranında.
- [LAME](https://lame.sourceforge.io/) 3.100, LGPL. CMake kaynağı doğrular ve ayrı paylaşılan kitaplık üretir. Kaynak adresi ve lisanslar assets/licenses altında.
- [Dikte](https://github.com/yusufipk/dikte) etkileşim araştırması için incelendi. Uygulama kodu bağımsız yazıldı.

## Fiziksel cihaz kontrolü

POCO X6 5G üzerinde Android 16 ile beş cihaz testi ve 15 JVM testi geçti. WAV, MP3, OGG Opus ve M4A dosyaları üretilip tekrar çözüldü. Türkçe canlı metin testi Windows'un yerel Tolga sesiyle üretilen bir örnekte ara sonuçları ve hedef ifadeyi doğrular. Kişisel ses kullanılmaz. Test için aşağıdaki komutları yalnızca bağlı fiziksel telefonla kullanın.

```powershell
.\scripts\make-test-phrase.ps1
.\gradlew.bat --no-daemon --max-workers=2 :app:connectedDebugAndroidTest
```

Mikrofon erişimi, duraklatma, yüzen düğme, mod geçişi, yerel arşiv ve tek satır altyazı telefonda ayrıca kontrol edildi. Alt ortadaki balon beklerken mikrofonu açmaz. Soğuk başlangıçta ses yakalama, ilk tanıma sonucundan önce başlayabilir. Uzun süreli pil tüketimi, ekran kilidi, farklı WhatsApp dosyaları ve cihazlar arası paylaşım ayrıca sınanmalıdır.
