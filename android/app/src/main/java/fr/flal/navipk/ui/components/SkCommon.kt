package fr.flal.navipk.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DiscFull
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import fr.flal.navipk.ui.theme.*

@Composable
fun CachedArtworkImage(
    imageUrl: String?,
    cacheKey: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: androidx.compose.ui.layout.ContentScale = androidx.compose.ui.layout.ContentScale.Crop,
    fallbackImageUrl: String? = null
) {
    val context = LocalContext.current
    val activeUrlState = androidx.compose.runtime.remember(imageUrl, fallbackImageUrl) {
        androidx.compose.runtime.mutableStateOf(imageUrl)
    }
    val activeUrl = activeUrlState.value
    val request = androidx.compose.runtime.remember(activeUrl, cacheKey, context) {
        activeUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey("$cacheKey:$url")
                .diskCacheKey("$cacheKey:$url")
                .crossfade(180)
                .build()
        }
    }
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        onError = {
            if (fallbackImageUrl != null && activeUrl != fallbackImageUrl) {
                activeUrlState.value = fallbackImageUrl
            }
        }
    )
}

@Composable
fun SkTopBar(
    title: String,
    showBack: Boolean = false,
    onBack: (() -> Unit)? = null,
    onOpenSearch: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null
) {
    Surface(
        color = NearBlack.copy(alpha = 0.98f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(74.dp)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showBack && onBack != null) {
                    Surface(
                        onClick = onBack,
                        shape = CircleShape,
                        color = SurfaceVariantDark,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Brush.linearGradient(listOf(AccentBlue, AccentIndigo))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("SK", color = NearBlack, fontSize = 14.sp, fontWeight = FontWeight.Black)
                    }
                }

                Spacer(Modifier.width(13.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        if (title.equals("sk music player", ignoreCase = true)) "YOUR MUSIC SPACE" else "SK MUSIC PLAYER",
                        color = AccentBlue,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        title,
                        color = TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.45).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (onOpenSearch != null) {
                    Surface(
                        onClick = onOpenSearch,
                        shape = CircleShape,
                        color = SurfaceVariantDark,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Search, contentDescription = "Search", tint = AccentBlue, modifier = Modifier.size(21.dp))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (onOpenSettings != null) {
                    Surface(
                        onClick = onOpenSettings,
                        shape = CircleShape,
                        color = SurfaceVariantDark,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = TextPrimary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            HorizontalDivider(color = SkCardBorder.copy(alpha = 0.65f), thickness = 1.dp)
        }
    }
}

enum class LibrarySection { SONGS, ARTISTS, ALBUMS, YEARS }

@Composable
fun LibrarySegmentedSwitcher(
    active: LibrarySection,
    onNavigateToSongs: () -> Unit,
    onNavigateToArtists: () -> Unit,
    onNavigateToAlbums: () -> Unit,
    onNavigateToYears: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(SurfaceDark).border(1.dp, SkCardBorder, RoundedCornerShape(24.dp))
            .padding(5.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        SegmentedTabItem("Songs", Icons.Default.MusicNote, active == LibrarySection.SONGS, onNavigateToSongs)
        SegmentedTabItem("Artists", Icons.Default.People, active == LibrarySection.ARTISTS, onNavigateToArtists)
        SegmentedTabItem("Albums", Icons.Default.DiscFull, active == LibrarySection.ALBUMS, onNavigateToAlbums)
        SegmentedTabItem("By year", Icons.Default.CalendarMonth, active == LibrarySection.YEARS, onNavigateToYears)
    }
}

@Composable
private fun SegmentedTabItem(label: String, icon: ImageVector, isActive: Boolean, onClick: () -> Unit) {
    val background by animateColorAsState(
        if (isActive) AccentBlue.copy(alpha = 0.18f) else Color.Transparent,
        animationSpec = spring(stiffness = 500f),
        label = "libraryTabBackground"
    )
    val foreground by animateColorAsState(
        if (isActive) AccentBlue else TextSecondary,
        animationSpec = spring(stiffness = 500f),
        label = "libraryTabForeground"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(background)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(7.dp))
        Text(label, color = foreground, fontSize = 12.sp, fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}
