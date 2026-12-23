package com.wmusic.app
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
class MainActivity:ComponentActivity(){override fun onCreate(b:Bundle?){super.onCreate(b);Player.init(this);setContent{Text("wmusic")}}}
