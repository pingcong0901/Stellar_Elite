package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

@Composable
actual fun PlatformSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier, onCard: Boolean) =
    MaterialSegmented(options, selected, onSelect, modifier)

@Composable
actual fun PlatformMenuButton(symbol: String, icon: ImageVector, contentDescription: String, actions: List<MenuAction>, circle: Boolean, modifier: Modifier) =
    MaterialMenuButton(icon, contentDescription, actions, circle, modifier)

@Composable
actual fun PlatformCircleButton(symbol: String, icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier, onDark: Boolean) =
    MaterialCircleButton(icon, contentDescription, onClick, modifier, onDark)

@Composable
actual fun PlatformIconButton(symbol: String, icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier, badge: Int) =
    MaterialIconButton(icon, contentDescription, onClick, modifier, badge)

@Composable
actual fun PlatformTitleMenu(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) =
    MaterialTitleMenu(title, options, selected, onSelect, modifier)

@Composable
actual fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier) =
    MaterialSearchField(value, onChange, placeholder, modifier)
