package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.math.ModelExportFormat
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SonicPalette
import com.example.ui.theme.SonicTextStyles

@Composable
fun ExportModelDialog(
    defaultTitle: String,
    isActiveSession: Boolean,
    frameCount: Int,
    onDismiss: () -> Unit,
    onSaveToFile: (format: ModelExportFormat, includeFrames: Boolean, title: String) -> Unit,
    onShareText: (format: ModelExportFormat, includeFrames: Boolean, title: String) -> Unit,
    onExportReport: ((type: String, title: String) -> Unit)? = null
) {
    var selectedFormat by remember { mutableStateOf(ModelExportFormat.TXT) }
    var includeFrames by remember { mutableStateOf(true) }
    var title by remember { mutableStateOf(defaultTitle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SonicPalette.GraphiteCard,
        titleContentColor = SonicPalette.WarmWhite,
        textContentColor = SonicPalette.SoftGrey,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Export Sound Model", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "$frameCount frames · FFT, MFCC, PCA matrix & topology",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isActiveSession) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Model Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_model_title_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SonicPalette.AmberLuminous,
                            unfocusedBorderColor = SonicPalette.HairlineBorder,
                            focusedTextColor = SonicPalette.WarmWhite,
                            unfocusedTextColor = SonicPalette.WarmWhite
                        )
                    )
                }

                Text("SELECT FORMAT", style = SonicTextStyles.MicroTag)

                ModelExportFormat.entries.forEach { format ->
                    val isSelected = format == selectedFormat
                    val accent = when (format) {
                        ModelExportFormat.TXT -> SonicPalette.AmberLuminous
                        ModelExportFormat.JSON -> SonicPalette.OrganicGreen
                        ModelExportFormat.PYTHON -> SonicPalette.WarmOrange
                        ModelExportFormat.CSV -> SonicPalette.MutedCyan
                    }
                    val bg by animateColorAsState(
                        if (isSelected) accent.copy(alpha = 0.16f) else SonicPalette.GraphiteRecessed,
                        tween(160),
                        label = "fmt_bg"
                    )
                    val icon = when (format) {
                        ModelExportFormat.TXT -> Icons.Rounded.Description
                        ModelExportFormat.JSON -> Icons.Rounded.Code
                        ModelExportFormat.PYTHON -> Icons.Rounded.Code
                        ModelExportFormat.CSV -> Icons.Rounded.TableChart
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(bg)
                            .border(
                                1.dp,
                                if (isSelected) accent.copy(alpha = 0.72f) else SonicPalette.HairlineBorder,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { selectedFormat = format }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                            .testTag("export_format_${format.extension}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = format.label,
                            tint = if (isSelected) accent else SonicPalette.SoftGrey,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = format.label,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = MaterialTheme.typography.labelMedium.fontSize,
                                    color = if (isSelected) accent else SonicPalette.WarmWhite
                                )
                                Text(
                                    text = ".${format.extension}",
                                    style = SonicTextStyles.MicroTag.copy(color = SonicPalette.DimGrey)
                                )
                            }
                            Text(
                                text = format.description,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2
                            )
                        }
                    }
                }

                if (selectedFormat == ModelExportFormat.TXT || selectedFormat == ModelExportFormat.JSON) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Include frame-by-frame vectors",
                                style = MaterialTheme.typography.bodyMedium.copy(color = SonicPalette.WarmWhite)
                            )
                            Text(
                                text = "Appends all $frameCount timestamps, PC1-3 & MFCCs",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(
                            checked = includeFrames,
                            onCheckedChange = { includeFrames = it },
                            modifier = Modifier.testTag("export_include_frames_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = SonicPalette.ObsidianVoid,
                                checkedTrackColor = SonicPalette.OrganicGreen
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(SonicPalette.GraphiteRecessed)
                            .border(1.dp, SonicPalette.HairlineBorder, RoundedCornerShape(13.dp))
                            .clickable { onShareText(selectedFormat, includeFrames, title) }
                            .padding(horizontal = 10.dp)
                            .testTag("export_share_button"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share model text",
                            tint = SonicPalette.SoftGrey,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SHARE",
                            style = SonicTextStyles.MicroTag.copy(color = SonicPalette.WarmWhite)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1.25f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(SonicPalette.AmberLuminous)
                            .clickable { onSaveToFile(selectedFormat, includeFrames, title) }
                            .padding(horizontal = 10.dp)
                            .testTag("export_save_file_button"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Save model file",
                            tint = SonicPalette.ObsidianVoid,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SAVE .${selectedFormat.extension.uppercase()}",
                            style = SonicTextStyles.MicroTag.copy(
                                color = SonicPalette.ObsidianVoid,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }

                if (onExportReport != null && isActiveSession) {
                    Text(
                        text = "VISUAL LAB REPORT (A4)",
                        style = SonicTextStyles.MicroTag.copy(color = SonicPalette.SoftGrey),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(SonicPalette.OrganicGreenTint)
                                .border(1.dp, SonicPalette.OrganicGreen.copy(alpha = 0.5f), RoundedCornerShape(13.dp))
                                .clickable { onExportReport("png", title) }
                                .padding(horizontal = 10.dp)
                                .testTag("export_report_png_button"),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = "Export PNG lab report",
                                tint = SonicPalette.OrganicGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "PNG REPORT",
                                style = SonicTextStyles.MicroTag.copy(color = SonicPalette.OrganicGreen)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(SonicPalette.AmberTint)
                                .border(1.dp, SonicPalette.AmberLuminous.copy(alpha = 0.5f), RoundedCornerShape(13.dp))
                                .clickable { onExportReport("pdf", title) }
                                .padding(horizontal = 10.dp)
                                .testTag("export_report_pdf_button"),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureAsPdf,
                                contentDescription = "Export PDF lab report",
                                tint = SonicPalette.AmberLuminous,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "PDF REPORT",
                                style = SonicTextStyles.MicroTag.copy(color = SonicPalette.AmberLuminous)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CLOSE", color = SonicPalette.SoftGrey)
            }
        }
    )
}
