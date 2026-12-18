package com.example.arkanoid

import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val game = findViewById<GameView>(R.id.gameView)
        val pause = findViewById<Button>(R.id.pause)
        findViewById<Button>(R.id.reset).setOnClickListener {
            game.resetGame()
            pause.text = "Пауза"
        }
        pause.setOnClickListener {
            val paused = game.togglePause()
            pause.text = if (paused) "Продолжить" else "Пауза"
        }
    }
}
