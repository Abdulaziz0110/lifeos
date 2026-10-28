package uz.lifeos.app.data

import android.content.Context
import androidx.room.withTransaction
import uz.lifeos.app.R
import uz.lifeos.app.data.db.ActivityEntity
import uz.lifeos.app.data.db.CategoryEntity
import uz.lifeos.app.data.db.LifeOsDatabase
import uz.lifeos.app.domain.ActivityType
import uz.lifeos.app.domain.CategoryKind
import uz.lifeos.app.domain.Ids

/**
 * Boshlang'ich ma'lumotlar (24.5): faqat kategoriyalar va faoliyatlar.
 * Soxta tranzaksiya/sessiya/vazifa YARATILMAYDI. Nomlar seed paytidagi til bo'yicha.
 */
object Seeder {
    private data class Cat(val key: String, val res: Int, val kind: CategoryKind, val color: String)
    private data class Act(val key: String, val res: Int, val type: ActivityType, val color: String, val maxMin: Int, val favorite: Boolean)

    private val categories = listOf(
        Cat("food", R.string.cat_food, CategoryKind.EXPENSE, "#5F8F1F"),
        Cat("transport", R.string.cat_transport, CategoryKind.EXPENSE, "#2F63CC"),
        Cat("housing", R.string.cat_housing, CategoryKind.EXPENSE, "#8B5E3C"),
        Cat("communication", R.string.cat_communication, CategoryKind.EXPENSE, "#0F6B6E"),
        Cat("clothes", R.string.cat_clothes, CategoryKind.EXPENSE, "#C2417A"),
        Cat("health", R.string.cat_health, CategoryKind.EXPENSE, "#C8392F"),
        Cat("education", R.string.cat_education, CategoryKind.EXPENSE, "#7A4FD1"),
        Cat("leisure", R.string.cat_leisure, CategoryKind.EXPENSE, "#D9731A"),
        Cat("gifts", R.string.cat_gifts, CategoryKind.EXPENSE, "#B28A00"),
        Cat("work_expenses", R.string.cat_work_expenses, CategoryKind.EXPENSE, "#4A6A8A"),
        Cat("taxes", R.string.cat_taxes, CategoryKind.EXPENSE, "#6B7480"),
        Cat("fees", R.string.cat_fees, CategoryKind.EXPENSE, "#6B7480"),
        Cat("other_expense", R.string.cat_other, CategoryKind.EXPENSE, "#6B7480"),
        Cat("adjustment", R.string.cat_adjustment, CategoryKind.EXPENSE, "#6B7480"),
        Cat("salary", R.string.cat_salary, CategoryKind.INCOME, "#1F8F6F"),
        Cat("bonus", R.string.cat_bonus, CategoryKind.INCOME, "#1F8F6F"),
        Cat("allowance", R.string.cat_allowance, CategoryKind.INCOME, "#2F63CC"),
        Cat("side_income", R.string.cat_side_income, CategoryKind.INCOME, "#5F8F1F"),
        Cat("refund_income", R.string.cat_refund, CategoryKind.INCOME, "#0F6B6E"),
        Cat("other_income", R.string.cat_other, CategoryKind.INCOME, "#6B7480"),
    )

    private val activities = listOf(
        Act("work", R.string.act_work, ActivityType.WORK, "#0F6B6E", 14 * 60, true),
        Act("rest", R.string.act_rest, ActivityType.REST, "#5F8F1F", 6 * 60, true),
        Act("transit", R.string.act_transit, ActivityType.TRANSIT, "#2F63CC", 4 * 60, true),
        Act("meal", R.string.act_meal, ActivityType.REST, "#D9731A", 3 * 60, true),
        Act("sleep", R.string.act_sleep, ActivityType.REST, "#4A6A8A", 14 * 60, false),
        Act("study", R.string.act_study, ActivityType.OTHER, "#7A4FD1", 8 * 60, true),
        Act("family", R.string.act_family, ActivityType.OTHER, "#C2417A", 12 * 60, false),
        Act("sport", R.string.act_sport, ActivityType.OTHER, "#C8392F", 4 * 60, false),
        Act("other", R.string.act_other, ActivityType.OTHER, "#6B7480", 12 * 60, false),
    )

    suspend fun seedIfEmpty(context: Context, db: LifeOsDatabase) {
        db.withTransaction {
            if (db.ledger().categoryCount() == 0) {
                categories.forEachIndexed { i, c ->
                    db.ledger().insertCategory(
                        CategoryEntity(uuid = Ids.uuid(), name = context.getString(c.res), kind = c.kind.name, systemKey = c.key, colorHex = c.color, sortOrder = i)
                    )
                }
            }
            if (db.time().activities().isEmpty()) {
                activities.forEachIndexed { i, a ->
                    db.time().insertActivity(
                        ActivityEntity(uuid = Ids.uuid(), name = context.getString(a.res), type = a.type.name, colorHex = a.color,
                            systemKey = a.key, maxExpectedMinutes = a.maxMin, favorite = a.favorite, sortOrder = i)
                    )
                }
            }
        }
    }
}
