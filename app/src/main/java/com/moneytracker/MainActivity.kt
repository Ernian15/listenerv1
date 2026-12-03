package com.moneytracker

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf

class MainActivity : ComponentActivity() {
    private val vm: VM by viewModels()
    private val openPage = mutableStateOf<String?>(null)

    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openPage.value = intent?.getStringExtra("page")
        askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { Root(vm, openPage) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openPage.value = intent.getStringExtra("page")
    }
}
