package com.luthfikarim.bagiwaris.ui.common

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.luthfikarim.bagiwaris.domain.AssetType
import com.luthfikarim.bagiwaris.domain.FormatUtils
import com.luthfikarim.bagiwaris.domain.Gender
import com.luthfikarim.bagiwaris.domain.WarisResult
import com.luthfikarim.bagiwaris.domain.tirkah.AssetAllocationEngine
import com.luthfikarim.bagiwaris.domain.tirkah.EqualizationEngine
import com.luthfikarim.bagiwaris.domain.tirkah.TirkahCase
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Renders high-resolution, cleanly structured PNG reports for both standard Faraid calculations
 * and full Tirkah Multi-Asset Allocation cases, with Gallery save (MediaStore) and FileProvider sharing.
 */
object PngReportExporter {

    private const val WIDTH = 1080
    private const val MARGIN = 48f
    private const val CONTENT_WIDTH = (WIDTH - MARGIN * 2).toInt()

    private val colorBg = 0xFFF4F7F5.toInt()
    private val colorWhite = 0xFFFFFFFF.toInt()
    private val colorEmeraldDark = 0xFF0A4332.toInt()
    private val colorEmerald = 0xFF0F5E47.toInt()
    private val colorEmeraldSoft = 0xFFE8F5F0.toInt()
    private val colorGold = 0xFFC8921A.toInt()
    private val colorGoldBright = 0xFFF2C94C.toInt()
    private val colorTextPrimary = 0xFF16221E.toInt()
    private val colorTextSecondary = 0xFF4E5F59.toInt()
    private val colorTextMuted = 0xFF7E908A.toInt()
    private val colorBorder = 0xFFE0E7E3.toInt()
    private val colorDanger = 0xFFC62828.toInt()

    fun renderFaraidResultBitmap(result: WarisResult): Bitmap {
        val blocks = mutableListOf<ReportBlock>()
        val input = result.input
        val asset = input.assetType
        val prefix = if (input.gender == Gender.LAKI_LAKI) "Almarhum" else "Almarhumah"
        val pewarisName = "$prefix ${input.namaPewaris.ifBlank { "Pewaris" }}"
        val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())

        blocks += ReportBlock.Header(
            title = "LAPORAN PEMBAGIAN WARIS (FARAID)",
            subtitle = "$pewarisName  •  $dateStr",
            badge = result.specialCase.label.uppercase(),
            heroLabel = "Total Harta Bersih Dibagikan",
            heroValue = FormatUtils.formatAmount(result.hartaBersih, asset),
            metaLine = "Asal Masalah: ${if (result.asalMasalahAwal != result.asalMasalahAkhir) "${result.asalMasalahAwal} → ${result.asalMasalahAkhir}" else "${result.asalMasalahAkhir}"}   •   Jenis Harta: ${asset.label}"
        )

        val totalDed = result.biayaJenazah + result.hutang + result.wasiatDiakui
        if (totalDed > 0) {
            blocks += ReportBlock.NoteCard(
                title = "Potongan Kewajiban (Tirkah)",
                body = buildString {
                    append("Harta Kotor: ${FormatUtils.formatAmount(result.hartaKotor, asset)}")
                    if (result.biayaJenazah > 0) append("\n• Biaya Jenazah (Tajhiz): −${FormatUtils.formatAmount(result.biayaJenazah, asset)}")
                    if (result.hutang > 0) append("\n• Pelunasan Hutang (Dain): −${FormatUtils.formatAmount(result.hutang, asset)}")
                    if (result.wasiatDiakui > 0) {
                        val cap = if (result.wasiatMelebihiSepertiga) " (dibatasi maks 1/3)" else ""
                        append("\n• Wasiat: −${FormatUtils.formatAmount(result.wasiatDiakui, asset)}$cap")
                    }
                }
            )
        }

        if (!result.specialCaseNote.isNullOrBlank()) {
            blocks += ReportBlock.NoteCard(
                title = "Catatan Khusus Faraid",
                body = result.specialCaseNote
            )
        }

        blocks += ReportBlock.SectionHeader("Rincian Bagian Ahli Waris & Dalil")
        for (share in result.shares) {
            val countText = if (share.count > 1 && !share.heirName.contains("orang")) " (${share.count} orang)" else ""
            val fracText = if (share.initialFraction != null && share.initialFraction != share.finalFraction) {
                "${share.initialFraction.toDisplayString()} → ${share.finalFraction.toDisplayString()} (${FormatUtils.formatPercentage(share.percentage)})"
            } else {
                "${share.finalFraction.toDisplayString()} (${FormatUtils.formatPercentage(share.percentage)})"
            }
            val subLine = if (share.count > 1) {
                "Per orang: ${FormatUtils.formatAmount(share.perPersonAmount, asset)} (${share.perPersonFraction.toDisplayString()})"
            } else null

            blocks += ReportBlock.ShareCard(
                title = "${share.heirName}$countText",
                badge = fracText,
                category = share.category.label,
                amount = FormatUtils.formatAmount(share.totalAmount, asset),
                perPerson = subLine,
                reason = "Dalil / Dasar: ${share.reason}"
            )
        }

        if (result.blockedHeirs.isNotEmpty()) {
            blocks += ReportBlock.SectionHeader("Ahli Waris Terhalang (Mahjub)")
            for (b in result.blockedHeirs) {
                blocks += ReportBlock.NoteCard(
                    title = "${b.heirName} (${b.count} orang) — MAHJUB",
                    body = b.reason,
                    isDanger = true
                )
            }
        }

        blocks += ReportBlock.Footer(
            "Dihitung dengan BagiWaris! mengacu pada QS. An-Nisa: 11, 12, 176 (Mazhab Syafi'i & KHI). " +
                "Untuk perkara sengketa, konsultasikan dengan ulama faraid atau Pengadilan Agama."
        )

        return drawBlocksToBitmap(blocks)
    }

    fun renderTirkahCaseBitmap(tirkahCase: TirkahCase): Bitmap {
        val synced = AssetAllocationEngine.syncFaraidTargets(tirkahCase)
        val summary = AssetAllocationEngine.computeEstateSummary(synced)
        val eval = EqualizationEngine.evaluate(synced)
        val blocks = mutableListOf<ReportBlock>()

        blocks += ReportBlock.Header(
            title = "LAPORAN DISTRIBUSI ASET TIRKAH",
            subtitle = "${synced.title}  •  Valuasi: ${synced.referenceValuationDate}",
            badge = synced.lifecycleStatus.label.uppercase(),
            heroLabel = "Total Harta Bersih Milik Pewaris",
            heroValue = FormatUtils.formatAmount(summary.netDistributableEstate, AssetType.UANG),
            metaLine = "Mode: ${synced.distributionMode.label}  •  ${synced.assets.size} Aset  •  ${synced.heirProfiles.size} Ahli Waris"
        )

        blocks += ReportBlock.SectionHeader("Ringkasan Alokasi & Penyeimbang Per Ahli Waris")
        for (rep in eval.heirReports) {
            val assetNames = rep.allocatedItems.mapNotNull { alloc ->
                val asset = synced.assets.firstOrNull { it.id == alloc.assetId }
                asset?.let { "${it.name} (${FormatUtils.formatAmount(alloc.allocatedAmount, AssetType.UANG)})" }
            }
            val assetsDesc = if (assetNames.isEmpty()) {
                "Belum ada aset dialokasikan."
            } else {
                "Aset diterima: " + assetNames.joinToString("; ")
            }
            val diffText = when {
                rep.netDifference > 1.0 -> "Selisih: Lebih +${FormatUtils.formatAmount(rep.netDifference, AssetType.UANG)} (${rep.status.label})"
                rep.netDifference < -1.0 -> "Selisih: Kurang −${FormatUtils.formatAmount(-rep.netDifference, AssetType.UANG)} (${rep.status.label})"
                else -> "Status: Seimbang"
            }
            blocks += ReportBlock.ShareCard(
                title = rep.heir.displayName,
                badge = "${rep.heir.fraction.toDisplayString()} • ${rep.status.label}",
                category = "Hak Faraid: ${FormatUtils.formatAmount(rep.targetEntitlement, AssetType.UANG)}  |  ${rep.heir.legalCapacity.label}",
                amount = "Diterima: ${FormatUtils.formatAmount(rep.receivedAssetsValue, AssetType.UANG)}",
                perPerson = diffText,
                reason = "$assetsDesc\nDalil: ${rep.heir.dalil}"
            )
        }

        if (eval.fiqhWarnings.isNotEmpty()) {
            blocks += ReportBlock.NoteCard(
                title = "Peringatan Fikih & Perlindungan Hukum",
                body = eval.fiqhWarnings.joinToString("\n• ", prefix = "• "),
                isDanger = eval.hasMinorProtectionViolation
            )
        }

        blocks += ReportBlock.Footer(
            "Dokumen Tirkah BagiWaris! • Jumlah jejak audit tercatat: ${synced.auditLogs.size} aktivitas. " +
                "Rekomendasi teknis bukan putusan hukum; sahnya pembagian barang/kompensasi mengikuti kaidah Faraid & Taradhi Mazhab Syafi'i."
        )

        return drawBlocksToBitmap(blocks)
    }

    /**
     * Saves a PNG bitmap to device Gallery (Pictures/BagiWaris) via MediaStore.
     */
    fun saveToGallery(context: Context, bitmap: Bitmap, fileNamePrefix: String): Result<String> {
        return try {
            val safeName = "${fileNamePrefix}_${System.currentTimeMillis()}.png"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, safeName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/BagiWaris")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return Result.failure(IllegalStateException("Gagal membuat entri galeri"))
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: return Result.failure(IllegalStateException("Gagal menulis gambar PNG"))
                Result.success("Pictures/BagiWaris/$safeName")
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "BagiWaris").apply { mkdirs() }
                val file = File(dir, safeName)
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                Result.success(file.absolutePath)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Exports bitmap to app cache and launches Android Share Sheet with image/png via FileProvider.
     */
    fun sharePng(context: Context, bitmap: Bitmap, fileNamePrefix: String, chooserTitle: String): Result<Unit> {
        return try {
            val dir = File(context.cacheDir, "reports").apply { mkdirs() }
            val file = File(dir, "${fileNamePrefix}_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, chooserTitle))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private sealed class ReportBlock {
        data class Header(
            val title: String,
            val subtitle: String,
            val badge: String,
            val heroLabel: String,
            val heroValue: String,
            val metaLine: String
        ) : ReportBlock()

        data class SectionHeader(val title: String) : ReportBlock()

        data class ShareCard(
            val title: String,
            val badge: String,
            val category: String,
            val amount: String,
            val perPerson: String?,
            val reason: String
        ) : ReportBlock()

        data class NoteCard(
            val title: String,
            val body: String,
            val isDanger: Boolean = false
        ) : ReportBlock()

        data class Footer(val text: String) : ReportBlock()
    }

    private fun drawBlocksToBitmap(blocks: List<ReportBlock>): Bitmap {
        val tpTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorTextPrimary
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val tpSubtitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorTextSecondary
            textSize = 24f
        }
        val tpSmall = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorTextMuted
            textSize = 22f
        }
        val tpAmount = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorEmeraldDark
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // Pass 1: Measure exact total height
        var totalHeight = 0f
        for (block in blocks) {
            totalHeight += when (block) {
                is ReportBlock.Header -> 380f
                is ReportBlock.SectionHeader -> 78f
                is ReportBlock.ShareCard -> {
                    val reasonH = measureLayout(block.reason, tpSmall, CONTENT_WIDTH - 64).height
                    val extraPerPerson = if (block.perPerson != null) 46f else 0f
                    215f + extraPerPerson + reasonH
                }
                is ReportBlock.NoteCard -> {
                    val bodyH = measureLayout(block.body, tpSubtitle, CONTENT_WIDTH - 64).height
                    108f + bodyH
                }
                is ReportBlock.Footer -> {
                    val h = measureLayout(block.text, tpSmall, CONTENT_WIDTH).height
                    70f + h
                }
            }
        }

        val bitmapHeight = (totalHeight + 60f).toInt().coerceAtLeast(600)
        val bitmap = Bitmap.createBitmap(WIDTH, bitmapHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(colorBg)

        val rectPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = colorBorder
        }

        var y = 0f
        for (block in blocks) {
            when (block) {
                is ReportBlock.Header -> {
                    rectPaint.color = colorEmeraldDark
                    canvas.drawRect(0f, y, WIDTH.toFloat(), y + 350f, rectPaint)

                    val pWhiteBold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = colorWhite
                        textSize = 34f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    val pMutedLight = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFD4EBE3.toInt()
                        textSize = 23f
                    }
                    val pGold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = colorGoldBright
                        textSize = 22f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    val pHero = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = colorWhite
                        textSize = 48f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }

                    canvas.drawText(block.title, MARGIN, y + 66f, pWhiteBold)
                    canvas.drawText(block.subtitle, MARGIN, y + 104f, pMutedLight)

                    // Badge
                    rectPaint.color = colorWhite
                    val badgeW = pGold.measureText(block.badge) + 36f
                    canvas.drawRoundRect(RectF(MARGIN, y + 124f, MARGIN + badgeW, y + 164f), 20f, 20f, rectPaint)
                    val pBadgeText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = colorEmerald
                        textSize = 20f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    canvas.drawText(block.badge, MARGIN + 18f, y + 151f, pBadgeText)

                    canvas.drawText(block.heroLabel, MARGIN, y + 214f, pMutedLight)
                    canvas.drawText(block.heroValue, MARGIN, y + 270f, pHero)
                    canvas.drawText(block.metaLine, MARGIN, y + 318f, pGold)

                    y += 380f
                }

                is ReportBlock.SectionHeader -> {
                    val pSec = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = colorEmeraldDark
                        textSize = 28f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    canvas.drawText(block.title, MARGIN, y + 48f, pSec)
                    y += 78f
                }

                is ReportBlock.ShareCard -> {
                    val reasonLayout = measureLayout(block.reason, tpSmall, CONTENT_WIDTH - 64)
                    val extraPerPerson = if (block.perPerson != null) 46f else 0f
                    val cardH = 190f + extraPerPerson + reasonLayout.height
                    val rect = RectF(MARGIN, y, WIDTH - MARGIN, y + cardH)
                    rectPaint.color = colorWhite
                    canvas.drawRoundRect(rect, 24f, 24f, rectPaint)
                    canvas.drawRoundRect(rect, 24f, 24f, borderPaint)

                    // Left accent stripe
                    rectPaint.color = colorEmerald
                    canvas.drawRoundRect(RectF(MARGIN, y, MARGIN + 10f, y + cardH), 8f, 8f, rectPaint)

                    val leftX = MARGIN + 34f
                    canvas.drawText(block.title, leftX, y + 48f, tpTitle)

                    // Badge on right
                    val pBadge = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = colorEmerald
                        textSize = 21f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    val bw = pBadge.measureText(block.badge) + 28f
                    val bx = WIDTH - MARGIN - 24f - bw
                    rectPaint.color = colorEmeraldSoft
                    canvas.drawRoundRect(RectF(bx, y + 20f, bx + bw, y + 58f), 19f, 19f, rectPaint)
                    canvas.drawText(block.badge, bx + 14f, y + 46f, pBadge)

                    val pCat = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = colorGold
                        textSize = 22f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    canvas.drawText(block.category, leftX, y + 84f, pCat)
                    canvas.drawText(block.amount, leftX, y + 132f, tpAmount)

                    var innerY = y + 150f
                    if (block.perPerson != null) {
                        val pPer = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = colorEmeraldDark
                            textSize = 23f
                            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        }
                        canvas.drawText(block.perPerson, leftX, innerY + 26f, pPer)
                        innerY += 44f
                    }

                    canvas.save()
                    canvas.translate(leftX, innerY + 10f)
                    reasonLayout.draw(canvas)
                    canvas.restore()

                    y += cardH + 22f
                }

                is ReportBlock.NoteCard -> {
                    val bodyLayout = measureLayout(block.body, tpSubtitle, CONTENT_WIDTH - 64)
                    val cardH = 86f + bodyLayout.height
                    val rect = RectF(MARGIN, y, WIDTH - MARGIN, y + cardH)
                    rectPaint.color = if (block.isDanger) 0xFFFEECEC.toInt() else 0xFFFFF8E5.toInt()
                    canvas.drawRoundRect(rect, 20f, 20f, rectPaint)

                    val pHead = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (block.isDanger) colorDanger else colorGold
                        textSize = 25f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    canvas.drawText(block.title, MARGIN + 28f, y + 44f, pHead)

                    canvas.save()
                    canvas.translate(MARGIN + 28f, y + 60f)
                    bodyLayout.draw(canvas)
                    canvas.restore()

                    y += cardH + 20f
                }

                is ReportBlock.Footer -> {
                    val layout = measureLayout(block.text, tpSmall, CONTENT_WIDTH)
                    canvas.save()
                    canvas.translate(MARGIN, y + 18f)
                    layout.draw(canvas)
                    canvas.restore()
                    y += layout.height + 54f
                }
            }
        }

        return bitmap
    }

    private fun measureLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(100))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(4f, 1.15f)
            .setIncludePad(false)
            .build()
    }
}
