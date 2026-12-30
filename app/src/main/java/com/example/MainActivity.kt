package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.data.ai.CropDiagnosisService
import com.example.data.local.CropDoctorDatabase
import com.example.data.local.LanguagePreferences
import com.example.data.repository.CropDoctorRepository
import com.example.ui.CropDoctorApp
import com.example.ui.theme.CropDoctorTheme
import com.example.ui.viewmodel.CropDoctorViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: CropDoctorViewModel by viewModels {
        val db = CropDoctorDatabase.getInstance(applicationContext)
        val repository = CropDoctorRepository(
            context = applicationContext,
            scanDao = db.scanDao(),
            languagePreferences = LanguagePreferences(applicationContext),
            diagnosisService = CropDiagnosisService()
        )
        CropDoctorViewModel.Factory(repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before rendering UI or creating ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            CropDoctorTheme {
                CropDoctorApp(viewModel = viewModel)
            }
        }
    }
}
