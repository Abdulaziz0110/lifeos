# Fon ishi va batareya (OEM)

Ba'zi telefonlar fon ishlarini o'chiradi: unutilgan timer eslatmasi, maosh kuni xabari kechikishi mumkin.
Ilova buni hisobga oladi: **ilova ochilganda** kechikkan ishlar darhol bajariladi (watchdog), qayta yuklashdan keyin bildirishnoma va widget tiklanadi.

Tavsiya etilgan sozlamalar (Sozlamalar → Batareya va fon ishi → *Ilova ma'lumotlari*):
- **Xiaomi / Redmi / POCO (MIUI, HyperOS):** Batareya → "Cheklovsiz"; Ruxsatlar → Avtostart — yoqing.
- **Samsung:** Batareya → "Cheklanmagan"; "Uxlayotgan ilovalar" ro'yxatidan chiqaring.
- **Huawei / Honor:** Ilovani ishga tushirish → qo'lda boshqarish (hammasini yoqing).
- **Oppo / Realme / OnePlus (ColorOS):** Batareya → fon faoliyatiga ruxsat; Avtostart.
- **Vivo / iQOO:** Fon quvvat sarfi → ruxsat; Avtostart.
- **Tecno / Infinix (HiOS/XOS):** Telefon menejeri → Avtostart va fon ishiga ruxsat.

Ilova batareya optimizatsiyasini o'zi chetlab o'tmaydi va `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` ruxsatini so'ramaydi.
