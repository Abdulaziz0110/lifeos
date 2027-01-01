# LIFE OS: STATUS

Versiya 2.0, baza sxemasi v2, zaxira formati 1.

## VERIFIED (ishga tushirib tekshirilgan)
- Engine, repozitoriy, migratsiya (v1 -> v2), zaxira, Debitum importi testlari: GitHub Actions'da har build'da.
- Ekranlar (Robolectric, `ShotTest`): yorug', qorong'i, 320 dp + katta yozuv, bo'sh holat, tanishtiruv, vidjetlar. Qarz qaytarish va sarf yozish bosib bajariladi, summa bazadan tekshiriladi.
- Emulyator, Android 14 (`tools/smoke.py`): ichida ma'lumoti bor 1.0 ustiga R8 bilan qisqartirilgan 2.0 o'rnatiladi, summalar solishtiriladi, hamma ekran ochiladi, sarf yoziladi.

## IMPLEMENTED-UNVERIFIED (yozilgan, haqiqiy qurilmada sinalmagan)
- O'zi yangilanish (yuklab olish va so'ramasdan o'rnatish): birinchi marta keyingi versiya chiqqanda ishlaydi.
- Vidjetlar haqiqiy launcher'da (Samsung, Xiaomi va boshqalar), qulf ekranidagi bildirishnoma.
- Debitum importi haqiqiy zaxira faylida: fayl tuzilishi Debitum 1.7.2 manba kodidan olingan, testda shunday fayl yasab sinalgan.
- Android 9-13 va 15+.

## NOT-IMPLEMENTED
- Bank SMS'laridan avtomatik yozish, bo'lim bo'yicha alohida chegara, ilova qulfi (PIN), bulutga avtomatik zaxira.

`ACCOUNTING_RULES`, `ARCHITECTURE`, `TRACEABILITY`, `USER_GUIDE_UZ` hujjatlari 1.0 vaqtida yozilgan: ekran nomlari eskirgan, hisob qoidalari o'zgarmagan.
