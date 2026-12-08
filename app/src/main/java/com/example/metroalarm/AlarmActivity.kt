package com.example.metroalarm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val snooze = getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("snooze", 1)
        setContent {
            Column(
                Modifier.fillMaxSize().background(Color(0xFF111111)).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Get ready", color = Color.White, fontSize = 36.sp)
                Text("Your station is coming up", color = Color.White, fontSize = 20.sp)
                Button(onClick = { send(AlarmService.ACTION_STOP) }, modifier = Modifier.fillMaxWidth().height(72.dp)) {
                    Text("Dismiss", fontSize = 22.sp)
                }
                OutlinedButton(onClick = { send(AlarmService.ACTION_SNOOZE) }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Text("Snooze $snooze min", color = Color.White)
                }
            }
        }
    }

    private fun send(action: String) {
        startService(Intent(this, AlarmService::class.java).setAction(action))
        finish()
    }
}