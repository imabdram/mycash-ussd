package com.mycash.ussd

import android.app.Application
import com.mycash.ussd.data.AppDatabase
import com.mycash.ussd.data.SettingsStore
import com.mycash.ussd.service.MyCashForegroundService
import com.mycash.ussd.ussd.UssdQueue

class MyCashApp : Application() {
    lateinit var database: AppDatabase
        private set
    lateinit var settings: SettingsStore
        private set
    lateinit var queue: UssdQueue
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.build(this)
        settings = SettingsStore(this)
        queue = UssdQueue(this, database.transactionDao(), settings)
        MyCashForegroundService.start(this)
    }
}
