package com.anterago.minttea

import android.app.Application
import androidx.room.Room
import com.anterago.minttea.data.MintRepository
import com.anterago.minttea.data.Prefs
import com.anterago.minttea.data.local.MintTeaDatabase
import com.anterago.minttea.service.ReminderScheduler

/** تجميع التبعيات يدويًا (بلا Hilt) مع نسخة واحدة لكل عملية. */
object AppGraph {
    lateinit var app: Application
        private set

    val db: MintTeaDatabase by lazy {
        Room.databaseBuilder(app, MintTeaDatabase::class.java, "minttea.db")
            // قاعدة المرحلة صفر لم تُستخدم على جهاز قط؛ لا بيانات تحتاج ترحيلًا.
            .fallbackToDestructiveMigration(true)
            .build()
    }

    val prefs: Prefs by lazy { Prefs(app) }

    val reminders: ReminderScheduler by lazy { ReminderScheduler(app, prefs) }

    val repository: MintRepository by lazy {
        MintRepository(db).also { it.reminders = reminders }
    }

    fun init(application: Application) {
        app = application
    }
}
