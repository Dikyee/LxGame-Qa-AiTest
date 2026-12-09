<!-- translated-from: README.md @ 2edbe665d104 -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

Mika tabanlı Android oyun testi yardımcısı: doğal dil görevleri, dokunma kaydı ve sanal ekranda tekrar oynatma.

[Mika](https://github.com/wangzan101/Mika) · [APK 0.1.58](https://github.com/Dikyee/LxGame-Qa-AiTest/releases/tag/v0.1.58) · [English](../../README.md) · [简体中文](README.zh-CN.md)

## Özellikler

Kalıcı bellek, proje kayıtları, parametreli testler, öğretilmiş yerel görsel kurallar ve düğmelerle eşzamanlı sürekli hareket. Jev ve Poco isteğe bağlıdır. Sohbet, telefon kontrolü, tarayıcı, dosyalar ve sandbox korunur. LxGameQA markası ve sağlanan görseller kullanılır; bazı ayarlar gizlidir. Mika güncellemeleri kapalıdır; bu depodan elle güncelleyin.

## Başlangıç

Sürümden universal APK indirin. Kendi ana model adresinizi ve anahtarınızı ayarlayıp telefon kontrolünü hazırlayın. Güncellemeden sonra helper ve kullanılan Shizuku servisini yeniden başlatın. Oyun otomasyonunda proje, oyun ve yön seçip kısa kayıtla başlayın. En az Android 10; kontrolün ek gereksinimleri vardır. Kılavuz Android 12+, bağımsız arka plan ekran odağı için Android 14+ önerir. Linux sandbox yalnız arm64 destekler.

[Phone setup](../setup-guide.en.md)

## Kullanım

Ana ekranda başlangıcı hazırlayın, işlemleri kaydedip saklayın ve sanal oynatmayı etkinleştirin. Yardımcı ekranda aynı başlangıç ve düzeni hazırlayıp kaydı adıyla çağırın. Projeden başlatabilir, ayar veya bildirimden durdurabilirsiniz. Başlangıç koşulu ve bağımsız beklenen sonuç içeren testleri doğrudan veya sohbetle çalıştırın. Deterministik adımlar çalışırken model çağırmaz; görsel/uyarlamalı adımlar AI izni gerektirir. Girdilerin iletilmesi testin geçtiğini kanıtlamaz.

Yerel kontrol kalibrasyon ve görsel kural öğretimi/onayı gerektirir; genel öğrenen oyun modeli değildir. Jev karar modunda ayarlanır; sınırlı kontrolden önce gözlemi deneyin. System One Bearer ve `state` kullanır. Poco uyumlu oyun test paketi ve kimlik bağlama gerektirir. Gömülü anahtar yoktur; seçilen gözlem yapılandırılan servise gider. Dışa aktarılan kanıtlar görüntü ve düğüm metni içerebilir.

## 0.1.58 değişiklikleri

Tanıdık sahne eşleştirmesi hızlandı; eski/tekrarlı kareler ve süresi geçmiş bulut kararları reddedilir. Görseller korunur, durdurma hataları yalıtılır; sohbet girişi, daha sade helper iletimi ve tekrarlanabilir testler eklendi. Sanal oynatma, testler, Poco, önayarlar ve yerel kontrol devam eder. Kısmi masaüstü sonuçları tüm uygulamada 100× veya gerçek oyunda P95 altında 200ms kanıtlamaz.

[0.1.58](../LXGAMEQA_RELEASE_0.1.58.md)

## Derleme

JDK 17, Android SDK Platform 36 ve depodaki Gradle Wrapper kullanın. Çıktı app/build/outputs/apk/perf/. perf hata ayıklamaya kapalıdır ve makinenin Android debug/test sertifikasını kullanır; farklı imza üzerine güncellemeyi engelleyebilir.

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS: `./gradlew` · [Build](../LXGAMEQA_BUILD.md)

## Doğrulama ve sınırlar

0.1.58 derleme, kaynak, imza, hizalama ve bütünlük kontrollerini geçti. İlgili JVM kontrolleri: core 259 + Android host 94 başarılı. Tam paketlerde mevcut core 53 ve Android host 84 başarısızlık var; ilgili işlevleri etkileyebilir. Cihaz, emülatör ve oyun testi yapılmadı, kullanıcı yapar. Yakalama, rastgele engeller ve farklı başlangıç sonuçları etkiler. Durdurma/düzen kontrolleri korunur; kaldırmadan önce kayıtları dışa aktarın. universal APK 0.1.58 / code 59, com.wangzan101.mika, yerel test imzası, arm64-v8a / armeabi-v7a / x86 / x86_64.

[Assurance](../LXGAMEQA_ASSURANCE.md)

## Belgeler

Aşağıdaki kılavuzlara bakın. Üretilen bilgi ve model önayar listeleri İngilizce veya basitleştirilmiş Çince README içindedir.

- [Recording / replay](../LXGAMEQA_RECORDING.md)
- [Saved flows](../LXGAMEQA_SAVED_FLOWS.md)
- [Tests / Poco](../LXGAMEQA_GAME_TESTING.md)
- [Local control](../LXGAMEQA_LOCAL_REALTIME.md)
- [Jev](../dev/lxgameqa-realtime-control.md)
- [History](../../LXGAMEQA_CHANGES.md) / [Architecture](../dev/architecture.md)

## Lisans ve geri bildirim

Mika yazarı wangzan101; Apache-2.0, NOTICE ve üçüncü taraf atıfları korunur. Uyumluluk için paket, sınıf, araç, protokol ve yolların Mika adları tutulur. Görseller kullanıcıdan gelir. Sürüm, cihaz/OS, adımlar ve sonucu bildirin, anahtarları ve kişisel bilgileri kaldırın. Değişikliklerde testler, belgeler, üretilen listeler ve çeviriler birlikte güncellenir.

[LICENSE](../../LICENSE) · [NOTICE](../../NOTICE) · [Third-party notices](../../licenses/THIRD_PARTY_NOTICES.md) · [Issues](https://github.com/Dikyee/LxGame-Qa-AiTest/issues)

`./gradlew updateReadme`
