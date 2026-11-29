package com.bitvibe.app.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.bitvibe.app.ui.glass.glass

val TabItems = listOf(Screen.Home, Screen.Explore, Screen.YouTube, Screen.Library)

/** Which tab a route belongs to (playlist detail lives under Library). */
fun tabFor(route: String?): Screen? = when (route) {
    Screen.PlaylistDetail.route -> Screen.Library
    else -> TabItems.firstOrNull { it.route == route }
}

@Composable
fun BottomNavigationBar(navController: NavController, modifier: Modifier = Modifier) {
    val entry by navController.currentBackStackEntryAsState()
    GlassTabBar(
        selected = tabFor(entry?.destination?.route),
        onSelect = { screen ->
            navController.navigate(screen.route) {
                popUpTo(navController.graph.startDestinationId) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        },
        modifier = modifier
    )
}

/**
 * A floating glass capsule, like iOS's tab bar: a lighter glass pill slides under the selected tab.
 * Every tab keeps its label so the destinations are readable at a glance.
 */
@Composable
fun GlassTabBar(
    selected: Screen?,
    onSelect: (Screen) -> Unit,
    modifier: Modifier = Modifier,
    items: List<Screen> = TabItems,
) {
    val shape = RoundedCornerShape(32.dp)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .glass(shape)
    ) {
        val inset = 5.dp
        val slot = (maxWidth - inset * 2) / items.size
        val index = items.indexOf(selected)
        val pillX by animateDpAsState(
            targetValue = inset + slot * index.coerceAtLeast(0),
            animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
            label = "tabPill"
        )
        if (index >= 0) {
            Box(
                modifier = Modifier
                    .offset(x = pillX)
                    .padding(vertical = inset)
                    .width(slot)
                    .fillMaxHeight()
                    .background(Color.White.copy(alpha = 0.13f), RoundedCornerShape(28.dp))
                    .border(
                        1.dp,
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.04f))),
                        RoundedCornerShape(28.dp)
                    )
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = inset),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { screen ->
                val isSelected = screen == selected
                val color by animateColorAsState(
                    if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.72f),
                    label = "tabColor"
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics { this.selected = isSelected }
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                            role = Role.Tab
                        ) { onSelect(screen) }
                ) {
                    Icon(
                        imageVector = if (isSelected) screen.selectedIcon else screen.icon,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = screen.title,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = color,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
