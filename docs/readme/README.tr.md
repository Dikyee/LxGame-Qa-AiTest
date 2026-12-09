<!-- translated-from: README.md @ bc8ca1188ddf -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

[Mika](https://github.com/wangzan101/Mika) tabanlı Android yapay zekâ otomasyon yardımcısı. Kalibre edilmiş oyun kontrolleri, Jev kararları, elle yapılan dokunuşları kaydetme ve doğal dille tekrar oynatma sunar.

[English](../../README.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-Hant.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Türkçe](README.tr.md)

**0.1.58** derlenmiş yerel görsel eşleştirme, değişmez kareler, eski karar koruması, oyun otomasyonu kısayolu ve yeniden üretilebilir özellik testleri ekler. Bazı masaüstü işlemleri 100 katı aşar; tüm uygulama, gerçek oyun P95, kodun yarısının silinmesi ve sınırsız ispat doğrulanmamıştır. [Ölçümler ve kapsam](../LXGAMEQA_ASSURANCE.md) ile [yerel kontrol ayarları](../LXGAMEQA_LOCAL_REALTIME.md) sayfalarına bakın.

## Genel bakış

Sohbet, telefon kontrolü, tarayıcı, bellek, dosyalar ve Linux ortamını korur; oyun projeleri ve kayıt ekler. Hareket sürerken zıplama ve saldırı yapılabilir. Simge sağlanan ana işareti, karşılama ekranı tam görseli kullanır.

Mika hakkında, AI aramaları, WeChat, proaktif özellikler, başlangıçta kişisel yardımcı ve açık kaynak lisans girişleri gizlidir. Kod ve kayıtlı ayarlar korunur. Orijinal uygulama güncellemeleri kapalıdır; yeni güncelleme adresi yoktur.

## Başlangıç

Sağlanan APK'yı kurun veya derleyin. Araç çağırabilen ana modeli ve [telefon kontrolünü](../setup-guide.en.md) ayarlayın. Güncellemeden sonra helper veya Shizuku hizmetini yeniden başlatın. Oyun otomasyonunda proje, oyun ve yön seçin. Elle kayıt için Jev gerekmez.

Kurulum alt sınırı API 29, Android 10'dur. Telefon kontrolünün ek gereksinimleri vardır: devralınan rehber Android 12+, bağımsız arka plan odağı için Android 14+ önerir. Linux ortamı yalnızca arm64 içindir.

## Oyun ve Jev

Joystick merkezi, yarıçapı ve düğmeleri gerçek yerleşime göre kalibre edin; model karar modunda kendi Jev bağlantınızı yapılandırın. `skill` kısa beceri, `move` yönü tutma, `adaptive` adımlar arasında gözlem, `realtime` hareket sırasında niyet güncelleme, `probe` girişsiz gözlemdir. Önce gözlemi deneyin, sonra süre ve karar sayısını sınırlayın.

System One Bearer ve `state` kullanır. Görüntülü kararlar yapılandırılmış görüntü ve çoklu soru desteği gerektirir; anahtar veya ağ geçidi gömülü değildir. Ana model `phone_game_profiles` ve `phone_game_run` çağırır, Jev motor içinde karar verir; ayrı bir `jev` aracı değildir. Her karede yanıt garanti edilmez. [Sürekli kontrol](../dev/lxgameqa-realtime-control.md).

## Kaydedin, adıyla oynatın

Projede sanal ekran oynatmasına izin verin, benzersiz ad ve başlangıç açıklaması girin. Ana ekranda yüzen denetimlerle elle dokunmaları kaydedip saklayın. Düzenleme, silme ve JSON içe/dışa aktarma desteklenir; eski kayıt ve izinler geçerlidir.

Asistanın sanal ekranında aynı başlangıç ve düzeni hazırlayıp adıyla oynatma isteyin. AI gerçek kimlikleri ve `virtualScreenReplay` değerini kontrol edip `phone_game_replay` çağırır. Sohbet kendi görevinin sanal ekranını kullanır, gerekirse oyunu güvenle açar; aynı görevde `phone_launch_app` ile başlangıcı hazırlayabilirsiniz. Ayarlar kaydedilen boyut ve yoğunlukla özel ekran oluşturur. Tek parmakla hazırlık önizlemesi ve her tekrar için başlangıç onayı sunar. Sayfadan çıkınca hizmet sürer; bitince sonucu inceleyip ekranı kapatabilirsiniz. Hazırlık ve inceleme beş dakika bekler. Düzen kontrolü, gerçek olay ilerlemesi ve yerel raporlar eklendi; kullanıcının oyun sonucu işareti giriş iletiminden ayrıdır. Görüntü veya Jev gerekmez; bildirimden ya da ayarlardan durdurun. Ana ekranda hazırladıysanız Home ile oyunu arka plana alın. Kullanıcı veya başka görevlerin oyunu zorla taşınmaz. Elle durdurmadan sonra ayarlarda yeniden etkinleştirin; `phone_game_stop` ortak durdurma yoludur.

En fazla üç temas, kayıt başına 120 saniye ve 6000 olay; oynatma başına on tekrar ve toplam 120 saniye. helper tek bir doğrudan Type-B aygıta erişmelidir. `replay_complete` yalnızca giriş teslimidir, `gameplayVerified=false` olur. [Kayıt rehberi](../LXGAMEQA_RECORDING.md).

## Kaydedilmiş oyun testleri ve Poco

0.1.56, sohbetsiz doğrudan çalıştırma, tür kontrollü parametreler ve ön ayarlar, insan doğrulamalı kapsamlar ve kayıtlı adaylardan sınırlı Jev devralması ekler. Deterministik yürütme model isteği yapmaz. Visual ve Adaptive için açık AI izni ve ortak sınır gerekir. Doğrulama hatası ve kısmi girişten sonra otomatik kurtarma yapılmaz.[Kayıtlı akış kılavuzuna](../LXGAMEQA_SAVED_FLOWS.md) bakın.

0.1.55 sürümü proje başına oyun testleri ekler. Bir kaydı başlangıç koşulu ve bağımsız beklenen sonuçla kaydedip sohbetten görev sanal ekranında çalıştırabilirsiniz. Değişkenler, düğüm dokunuşları, koşullu bekleme, kayıtlı beceriler ve sınırlı Jev seçimi desteklenir. Tekrarlarda sıfırlama ve başlangıç doğrulaması gerekir. Eksik, eski, belirsiz veya eşlenmemiş kanıt doğrulanmamış kalır; girişin tamamlanması testi geçirmez.

Salt okunur Poco gözlemi incelenen Unity TCP ve Cocos JS/Creator WebSocket protokollerini destekler. Test oyunu benzersiz paket, ekran ve görev kimlik düğümü sağlamalıdır; bu Poco özelliği değil entegrasyon sözleşmesidir. Proje bilgisi, kalıcı ilerleme, yapılandırma karmaları, bağımsız doğrulama, insan etiketleri, karşılaştırmalar ve kanıt ZIP aktarımı vardır. Kesilen girişler otomatik sürdürülmez. Kanıtlar görüntü ve düğüm metni içerebilir; seçili durum yapılandırılmış karar modeline gönderilir.[Test ve Poco kılavuzuna](../LXGAMEQA_GAME_TESTING.md) bakın.

## Derleme

JDK 17, Android SDK Platform 36, Gradle Wrapper 8.11.1 ve SDK yolunu hazırlayın.

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS: `./gradlew :app:assemblePerf`. perf hata ayıklanamaz ve yerel debug/test sertifikası kullanır; orijinal sürüm imzası değildir. Başka bilgisayarın farklı imzasıyla verileri koruyarak güncelleme yapılacağı varsayılmamalıdır. Çıktı: app/build/outputs/apk/perf/. [Derleme](../LXGAMEQA_BUILD.md).

## Doğrulama ve sınırlar

0.1.52 APK kaynağı `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`'tür. Seçilen 165 core ve 42 Android JVM testi ile kaynak, imza, hizalama ve bütünlük denetimleri geçti; tüm depo testleri değildir. Gerçek cihaz, emülatör veya oyun denenmedi; kullanıcı doğrular.

Jev realtime/probe ve adaptive ilk kareyi beş saniyeye kadar yeniden dener ve tanılama sunar. Cihazlar yine `frame_unavailable` döndürebilir. Jev gözleme bağlıdır, sanal ekran kayıt oynatması görüntü yakalamayı gerektirmez. Oyun, Android kullanıcısı ve tam mantıksal boyutlar aynı olmalıdır. Doğal dönüş kayıttan farklı olabilir; oynatma sırasında dönüş veya hedef değişirse durur. Rastgelelik ve başlangıç sonucu etkiler. Görüntüler kendi Jev bağlantınıza gider; kayıtlarda anahtar, video veya görüntü yoktur. Kaldırmadan önce dışa aktarın.

## Belgeler

[Kayıt](../LXGAMEQA_RECORDING.md) · [Sürekli kontrol](../dev/lxgameqa-realtime-control.md) · [Kısa eylemler](../dev/lxgameqa-game-automation.md) · [Derleme](../LXGAMEQA_BUILD.md) · [Teslim](../LXGAMEQA_RELEASE_0.1.52.md) · [Değişiklikler](../../LXGAMEQA_CHANGES.md) · [Mimari](../dev/architecture.md)

Model ve bilgi listeleri İngilizce ve Basitleştirilmiş Çince README'dedir. Devralınan Mika belgelerindeki ayar girişleri bu sürümde geçerli olmayabilir.

## Katkı

[Bu depoda](https://github.com/Dikyee/LxGame-Qa-AiTest/issues) sürüm, cihaz, Android, istek ve sonucu bildirin; eklerden kimlik bilgilerini ve kişisel verileri çıkarın. Teknik sözleşmeleri koruyun veya geçiş tasarlayın; testleri ve belgeleri güncelleyin. Üretilen listeleri `./gradlew updateReadme` ile, çevirileri ve parmak izlerini birlikte güncelleyin.

## Lisans ve teşekkür

wangzan101'in Mika `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d` (0.1.49/50) sürümünden özelleştirmedir; resmî sürüm değildir. Görsel özelleştirme için sağlanmıştır. [Apache-2.0](../../LICENSE), [NOTICE](../../NOTICE), [üçüncü taraf bildirimleri](../../licenses/THIRD_PARTY_NOTICES.md) korunur. Uyumluluk için `com.wangzan101.mika`, paketler, sınıflar, araçlar, yollar ve protokol anahtarları kalır. Güncel sürüm 0.1.54/55'tür.
