package com.example.producitivityapp

import android.app.Application
import com.example.producitivityapp.fx.Haptics
import com.example.producitivityapp.fx.SoundFx
import com.example.producitivityapp.schedule.ScheduleRepo
import com.example.producitivityapp.timer.TimerEngine
import com.example.producitivityapp.timer.TimerNotifications

class AscendApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.example.producitivityapp.prefs.UserPrefs.init(this)
        SoundFx.init(this)
        Haptics.init(this)
        TimerNotifications.ensureChannels(this)
        TimerEngine.init(this)
        ScheduleRepo.init(this)
        com.example.producitivityapp.evals.EvalRepo.init(this)
        com.example.producitivityapp.data.JournalRepo.init(this)
        com.example.producitivityapp.data.NotesRepo.init(this)
        com.example.producitivityapp.data.Backup.refresh(this)
        com.example.producitivityapp.schedule.AlarmRingService.ensureChannel(this)
        com.example.producitivityapp.guard.AppGuard.init(this)
        com.example.producitivityapp.nudge.QuestNudges.schedule(this)
        com.example.producitivityapp.nudge.HabitReminders.ensureChannel(this)
        com.example.producitivityapp.fx.Music.init(this)
    }
}
