package com.lanphotonas.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lanphotonas.app.i18n.AppLanguage
import com.lanphotonas.app.i18n.LocalAppStrings

@Composable
fun LanguageSelector(
    current: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = current == AppLanguage.ZH,
            onClick = { onSelect(AppLanguage.ZH) },
            label = { Text(strings["language.zh"]) },
            modifier = Modifier.weight(1f),
        )
        FilterChip(
            selected = current == AppLanguage.EN,
            onClick = { onSelect(AppLanguage.EN) },
            label = { Text(strings["language.en"]) },
            modifier = Modifier.weight(1f),
        )
    }
}
