# Telefondan APK olish (kompyutersiz)

Kerak: GitHub hisobi, telefon brauzeri. Ikki fayl: **`LifeOS-project.zip`** va **`android-build.yml`**.

1. github.com → **New repository** → nom: `lifeos` → **Private** → *Create repository*.
2. **Add file → Create new file**. Nom maydoniga aynan yozing: `.github/workflows/android-build.yml`. `android-build.yml` faylining butun mazmunini joylang → **Commit changes**. (Birinchi run "ZIP topilmadi" deb xato berishi normal.)
3. **Add file → Upload files** → `LifeOS-project.zip` → **Commit changes**.
4. **Actions** → "Android Build". Run o'zi boshlanadi (bo'lmasa **Run workflow**). Birinchi build 10–15 daqiqa.
5. Run sahifasining pastida **Artifacts** → `LifeOS-…` ni yuklab oling (ZIP ichida APK) → oching → o'rnating ("Noma'lum manbalardan o'rnatish"ga ruxsat bering).

## Yangilash
Yangi `LifeOS-project.zip` ni yana **Upload files** bilan ildizga yuklang. Workflow uni ochadi, eski fayllar ustiga yozadi, commit qiladi va qayta quradi. Telefonda ma'lumotlar saqlanadi, chunki `applicationId` (`uz.lifeos.app`) va imzo kaliti o'zgarmaydi.

**O'rnatishdan oldin:** Ko'proq → Zaxira nusxa → *Hozir zaxira*.

## Imzo kaliti
Birinchi run `signing/personal.jks` ni yaratib, repo'ga commit qiladi. Shu bitta kalit bilan har bir build imzolanadi — aks holda Android yangilashni qabul qilmaydi va ilovani o'chirib qayta o'rnatishga to'g'ri keladi (ma'lumot yo'qoladi).
- Kalit paroli repo ichida ochiq — **repo Private bo'lsin**, APK'ni Play Store'ga yuklamang.
- `signing/` papkasini o'chirmang.

## Release (ixtiyoriy)
**Releases → Draft a new release** → tag `v1.0.0` → *Publish*. Workflow release APK'ni (R8, kichikroq va tezroq) Release'ga biriktiradi. Debug va release bir xil kalit bilan — bir-birining ustiga o'rnatiladi (versionCode oshib borsa).

## Muammo bo'lsa
Actions → qizil run → sahifa pastidagi **Summary** va `reports-…` artifact'dagi `build.log` ni yuboring.
