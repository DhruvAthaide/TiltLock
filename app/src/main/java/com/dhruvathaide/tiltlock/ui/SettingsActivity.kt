package com.dhruvathaide.tiltlock.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.SettingsRepository
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlin.math.roundToInt

/** The bar runs from 0 to 150, for sensitivities from 0.5 to 2.0. */
private const val MIN_SENSITIVITY: Float = 0.5f
private const val STEPS_PER_UNIT: Float = 100f

class SettingsActivity : AppCompatActivity() {

    private lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.blockScreenshots()
        setContentViewEdgeToEdge(R.layout.activity_settings)

        settings = SettingsRepository(this)

        val toolbar = findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { finish() }

        val seekSensitivity = findViewById<SeekBar>(R.id.seekSensitivity)
        val valSensitivity = findViewById<TextView>(R.id.valSensitivity)
        val switchPattern = findViewById<SwitchMaterial>(R.id.switchPattern)

        val current = settings.sensitivity
        seekSensitivity.progress = ((current - MIN_SENSITIVITY) * STEPS_PER_UNIT).roundToInt()
        updateSensitivityLabel(valSensitivity, current)

        seekSensitivity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                val value = MIN_SENSITIVITY + progress / STEPS_PER_UNIT
                updateSensitivityLabel(valSensitivity, value)
                settings.sensitivity = value
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })

        // Setup Switch
        switchPattern.isChecked = settings.showPattern
        switchPattern.setOnCheckedChangeListener { _, isChecked ->
            settings.showPattern = isChecked
        }

        val switchSound = findViewById<SwitchMaterial>(R.id.switchSound)
        switchSound.isChecked = settings.soundEnabled
        switchSound.setOnCheckedChangeListener { _, isChecked -> settings.soundEnabled = isChecked }

        val switchHaptic = findViewById<SwitchMaterial>(R.id.switchHaptic)
        switchHaptic.isChecked = settings.hapticsEnabled
        switchHaptic.setOnCheckedChangeListener { _, isChecked -> settings.hapticsEnabled = isChecked }

        val switchGlitch = findViewById<SwitchMaterial>(R.id.switchGlitch)
        switchGlitch.isChecked = settings.glitchEnabled
        switchGlitch.setOnCheckedChangeListener { _, isChecked -> settings.glitchEnabled = isChecked }

        findViewById<View>(R.id.rowChangeGesture).setOnClickListener { changeGesture() }
        findViewById<View>(R.id.rowAccessLog).setOnClickListener {
            startActivity(Intent(this, BreakInLogActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        enforceUnlocked()
    }

    private fun updateSensitivityLabel(view: TextView, value: Float) {
        view.text = getString(R.string.sensitivity_value, value)
    }
}
