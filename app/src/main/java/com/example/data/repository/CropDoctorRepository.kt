package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.example.data.ai.CropDiagnosisService
import com.example.data.local.LanguagePreferences
import com.example.data.local.ScanDao
import com.example.data.local.ScanEntity
import com.example.model.AppLanguage
import com.example.model.DiagnosisResult
import com.example.model.ScanHistoryItem
import com.example.model.Severity
import com.example.model.copyFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "CropDoctorRepository"
private const val MAX_IMAGE_DIMENSION = 1024

data class SavedScanOutput(
    val scanId: Long,
    val photoPath: String,
    val diagnosis: DiagnosisResult
)

class CropDoctorRepository(
    private val context: Context,
    private val scanDao: ScanDao,
    private val languagePreferences: LanguagePreferences,
    private val diagnosisService: CropDiagnosisService
) {
    val languageFlow: Flow<AppLanguage> = languagePreferences.languageFlow

    val historyFlow: Flow<List<ScanHistoryItem>> = scanDao.observeAll().map { entities ->
        entities.mapNotNull { entity -> entity.toDomainOrNull() }
    }

    suspend fun setLanguage(language: AppLanguage) {
        languagePreferences.setLanguage(language)
    }

    suspend fun prepareScanPhoto(uri: Uri): String = withContext(Dispatchers.IO) {
        val scansDir = File(context.filesDir, "scans").apply { mkdirs() }
        val outputFile = File(scansDir, "scan_${System.currentTimeMillis()}.jpg")

        val decoded = decodeSampledBitmap(uri, MAX_IMAGE_DIMENSION)
            ?: throw IllegalStateException("Could not decode image from URI")

        val rotated = applyExifRotation(uri, decoded)
        val scaled = scaleDownIfNeeded(rotated, MAX_IMAGE_DIMENSION)

        FileOutputStream(outputFile).use { stream ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, stream)
        }

        if (scaled !== rotated) scaled.recycle()
        if (rotated !== decoded) rotated.recycle()
        decoded.recycle()

        outputFile.absolutePath
    }

    suspend fun analyzeAndSave(
        photoPath: String,
        cropEnglishName: String?,
        language: AppLanguage
    ): SavedScanOutput {
        val bitmap = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(photoPath)
                ?: throw IllegalStateException("Saved photo could not be read")
        }

        val diagnosis = try {
            diagnosisService.analyzeLeaf(bitmap, cropEnglishName, language)
        } finally {
            bitmap.recycle()
        }

        val copy = copyFor(language)
        val title = when {
            !diagnosis.isPlant -> copy.notPlantTitle
            diagnosis.healthy -> copy.healthy
            diagnosis.diseaseName.isNotBlank() -> diagnosis.diseaseName
            else -> copy.problem
        }

        val entity = ScanEntity(
            title = title,
            cropLabel = diagnosis.crop.ifBlank { cropEnglishName.orEmpty() },
            isPlant = diagnosis.isPlant,
            healthy = diagnosis.healthy,
            severity = diagnosis.severity.wireValue,
            confidence = diagnosis.confidence,
            photoPath = photoPath,
            diagnosisJson = CropDiagnosisService.serializeDiagnosisJson(diagnosis),
            timestampMillis = System.currentTimeMillis(),
            languageCode = language.code
        )

        val scanId = scanDao.insert(entity)
        return SavedScanOutput(scanId = scanId, photoPath = photoPath, diagnosis = diagnosis)
    }

    suspend fun deleteScan(item: ScanHistoryItem) {
        scanDao.deleteById(item.id)
        withContext(Dispatchers.IO) {
            runCatching { File(item.photoPath).delete() }
        }
    }

    suspend fun clearAllHistory() {
        scanDao.clearAll()
        withContext(Dispatchers.IO) {
            val scansDir = File(context.filesDir, "scans")
            scansDir.listFiles()?.forEach { runCatching { it.delete() } }
        }
    }

    private fun decodeSampledBitmap(uri: Uri, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val origMax = max(boundsOpts.outWidth, boundsOpts.outHeight)
        var sampleSize = 1
        while (origMax / (sampleSize * 2) >= maxDim) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun applyExifRotation(uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap

        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val currentMax = max(bitmap.width, bitmap.height)
        if (currentMax <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / currentMax.toFloat()
        val width = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private fun ScanEntity.toDomainOrNull(): ScanHistoryItem? {
        return try {
            val diagnosis = CropDiagnosisService.parseDiagnosisJson(diagnosisJson)
            ScanHistoryItem(
                id = id,
                title = title,
                cropLabel = cropLabel,
                isPlant = isPlant,
                healthy = healthy,
                severity = Severity.fromWire(severity),
                confidence = confidence,
                photoPath = photoPath,
                timestampMillis = timestampMillis,
                languageCode = languageCode,
                diagnosis = diagnosis
            )
        } catch (e: Exception) {
            Log.e(TAG, "Skipping corrupt scan entity id=$id", e)
            null
        }
    }
}
