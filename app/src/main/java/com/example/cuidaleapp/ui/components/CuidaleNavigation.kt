package com.example.cuidaleapp.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.cuidaleapp.R
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras

@Composable
fun CuidaleDrawerContent(
    nombre: String, 
    apellido: String, 
    fotoUrl: String, 
    rol: String = "", 
    isDark: Boolean, 
    onToggleTheme: () -> Unit, 
    onProfileClick: () -> Unit, 
    onFichaClick: () -> Unit, 
    onBilleteraClick: () -> Unit = {},
    onMapClick: () -> Unit = {},
    onHistorialClick: () -> Unit = {},
    onSettingsClick: () -> Unit,
    onSocialClick: () -> Unit,
    onLogoutClick: () -> Unit, 
    onCloseClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme; val customColors = CuidaleThemeExtras.customColors
    val accentColor = if (rol == "cuidador") colors.primary else customColors.successStrong
    val context = LocalContext.current
    
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(customColors.panelBackground)
            .padding(24.dp)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), 
            horizontalArrangement = Arrangement.SpaceBetween, 
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onCloseClick) { 
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close), tint = colors.onSurface) 
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isDark) Icons.Default.DarkMode else Icons.Default.LightMode, 
                    contentDescription = null, 
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = isDark, 
                    onCheckedChange = { onToggleTheme() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.primary,
                        checkedTrackColor = colors.primaryContainer
                    )
                )
            }
        }
        
        HorizontalDivider(modifier = Modifier.padding(bottom = 24.dp), color = colors.outlineVariant.copy(alpha = 0.3f))
        
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .clip(CircleShape)
                    .background(customColors.avatarBackground)
                    .border(3.dp, accentColor.copy(alpha = 0.4f), CircleShape), 
                contentAlignment = Alignment.Center
            ) {
                if (fotoUrl.isNotEmpty() && !fotoUrl.startsWith("res:")) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(fotoUrl)
                            .crossfade(true)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .build(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Person, 
                        contentDescription = null, 
                        modifier = Modifier.size(56.dp), 
                        tint = colors.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
                
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4CAF50))
                        .border(2.dp, customColors.panelBackground, CircleShape)
                        .align(Alignment.BottomEnd)
                        .offset(x = (-4).dp, y = (-4).dp)
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            val fullName = listOf(nombre, apellido).filter { it.isNotBlank() }.joinToString(" ").ifEmpty { stringResource(R.string.common_default_user) }
            
            Text(
                text = fullName,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            
            if (rol.isNotEmpty()) {
                Surface(
                    color = accentColor.copy(alpha = 0.15f), 
                    shape = RoundedCornerShape(8.dp), 
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Text(
                        text = rol.uppercase(), 
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), 
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp
                        ), 
                        color = accentColor
                    )
                }
            }
        }
        
        Spacer(modifier = Modifier.height(40.dp))
        
        Text(
            text = stringResource(R.string.nav_my_account),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
        
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.nav_my_profile), fontWeight = FontWeight.Bold) }, 
            selected = false, 
            onClick = onProfileClick, 
            icon = { Icon(Icons.Default.Person, contentDescription = null) }, 
            colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent)
        )
        NavigationDrawerItem(
            label = { Text(stringResource(if (rol == "cuidador") R.string.nav_ficha else R.string.nav_ficha_familiar), fontWeight = FontWeight.Bold) }, 
            selected = false, 
            onClick = onFichaClick, 
            icon = { Icon(Icons.Default.Badge, contentDescription = null) }, 
            colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent)
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.nav_billetera), fontWeight = FontWeight.Bold) },
            selected = false,
            onClick = onBilleteraClick,
            icon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = null) },
            colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent)
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Text(
            text = stringResource(R.string.nav_management),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )

        NavigationDrawerItem(
            label = { Text("Historial de solicitudes", fontWeight = FontWeight.Bold) }, 
            selected = false, 
            onClick = onHistorialClick, 
            icon = { Icon(Icons.Default.History, contentDescription = null) }, 
            colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent)
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.nav_social), fontWeight = FontWeight.Bold) }, 
            selected = false, 
            onClick = onSocialClick, 
            icon = { Icon(Icons.Default.Group, contentDescription = null) }, 
            colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent)
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.nav_settings), fontWeight = FontWeight.Bold) }, 
            selected = false, 
            onClick = onSettingsClick, 
            icon = { Icon(Icons.Default.Settings, contentDescription = null) }, 
            colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent)
        )
        
        Spacer(modifier = Modifier.weight(1f))
        
        OutlinedButton(
            onClick = onLogoutClick,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            shape = RoundedCornerShape(10.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.error),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surface, contentColor = colors.error)
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.nav_logout), style = MaterialTheme.typography.labelLarge)
        }

        Spacer(modifier = Modifier.height(16.dp))
        
        Text(
            text = stringResource(R.string.app_version_footer, stringResource(R.string.app_version), stringResource(R.string.app_name)),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant.copy(alpha = 0.4f)
        )
    }
}

@Composable
fun CuidaleSearchContent(
    allRegions: List<String>,
    selectedRegion: String,
    onRegionSelected: (String) -> Unit,
    allCommunes: List<String>,
    selectedCommunes: List<String>,
    onCommuneToggle: (String) -> Unit,
    onClearFilters: () -> Unit,
    onClose: () -> Unit,
    useProfilePreferences: Boolean = false,
    onTogglePreferences: (Boolean) -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = stringResource(R.string.search_button), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = colors.primary)
                if (selectedRegion.isNotEmpty() || selectedCommunes.isNotEmpty()) { TextButton(onClick = onClearFilters, modifier = Modifier.padding(start = 8.dp)) { Text(text = stringResource(R.string.search_clear_filters), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = colors.error) } }
            }
            IconButton(onClick = onClose) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(customColors.panelBackground.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.search_use_profile_prefs), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                Text(stringResource(R.string.search_use_profile_prefs_sub), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            Switch(checked = useProfilePreferences, onCheckedChange = onTogglePreferences)
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        CuidaleExposedDropdown(label = stringResource(R.string.search_filter_region), options = allRegions, selectedOption = selectedRegion, onOptionSelected = onRegionSelected, placeholder = stringResource(R.string.search_select_region))
        Spacer(modifier = Modifier.height(16.dp)); CuidaleMultiSelectDropdown(label = stringResource(R.string.search_filter_commune), options = allCommunes, selectedOptions = selectedCommunes, onOptionToggled = onCommuneToggle, maxSelection = 3, placeholder = if (selectedRegion.isEmpty()) stringResource(R.string.search_select_region_first) else stringResource(R.string.search_filter_commune), enabled = selectedRegion.isNotEmpty())
        Spacer(modifier = Modifier.height(24.dp))
    }
}

internal val LocalMainTabHeader = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun CuidaleBottomBar(
    selectedTab: String, 
    unreadCount: Int = 0, 
    pendingNotifs: Int = 0, 
    pendingRequests: Int = 0, 
    fotoUrl: String = "",
    onTabSelected: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surface,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            HorizontalDivider(color = colors.outline)
            Row(
                modifier = Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavItem(Icons.Default.Notifications, "Avisos", selectedTab == "notifications", pendingNotifs) { onTabSelected("notifications") }
                BottomNavItem(Icons.AutoMirrored.Filled.Assignment, "Solicitudes", selectedTab == "requests", pendingRequests) { onTabSelected("requests") }
                BottomNavItem(Icons.Default.Home, "Inicio", selectedTab == "home") { onTabSelected("home") }
                BottomNavItem(Icons.AutoMirrored.Filled.Chat, "Mensajes", selectedTab == "chats", unreadCount) { onTabSelected("chats") }
                BottomNavItem(Icons.Default.Person, "Perfil", selectedTab == "profile") { onTabSelected("profile") }
            }
        }
    }
}

@Composable
private fun RowScope.BottomNavItem(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    badgeCount: Int = 0,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (isSelected) colors.primary else colors.onSurfaceVariant
    Column(
        modifier = Modifier.weight(1f).heightIn(min = 56.dp)
            .selectable(isSelected, onClick = onClick, role = Role.Tab),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.width(32.dp).height(3.dp).background(if (isSelected) colors.primary else Color.Transparent))
        Spacer(Modifier.height(5.dp))
        BadgedBox(badge = {
            if (badgeCount > 0) {
                Badge(containerColor = colors.error, contentColor = colors.onError) {
                    Text(if (badgeCount > 9) "+" else badgeCount.toString())
                }
            }
        }) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Text(label, color = tint, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
    }
}
