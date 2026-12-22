package com.r7winterarc.app

import android.graphics.Color

/**
 * Redesign v2.2 — 4 thèmes alignés sur le même système (cartes bordées 1dp,
 * coins 16dp, champs distincts, accent unique, ambre d'alerte, danger en contour).
 * Les anciens index persistés 1..4 restent lisibles : 1 et 2 changent de nom et
 * de couleurs (Minimalisme Précis / Papier & Encre), 3 et 4 gardent leur esprit.
 * Tout index hors 1..4 retombe sur le thème 1, sans crash.
 */
data class Palette(
    val bg: Int, val card: Int, val cardAlt: Int, val text: Int, val muted: Int,
    val accent: Int, val accent2: Int, val onAccent: Int, val track: Int, val dark: Boolean,
    val border: Int, val field: Int, val disabled: Int, val danger: Int
)

object AppTheme {
    private fun c(hex: String): Int = Color.parseColor(hex)

    fun palette(theme: Int): Palette = when (theme) {
        2 -> Palette( // Papier & Encre (clair)
            bg = c("#F6F4EF"), card = c("#FFFFFF"), cardAlt = c("#F1EEE6"),
            text = c("#1C1B18"), muted = c("#6F6A5E"),
            accent = c("#1F6E58"), accent2 = c("#B45309"),
            onAccent = Color.WHITE, track = c("#E5E1D8"), dark = false,
            border = c("#E5E1D8"), field = c("#F1EEE6"), disabled = c("#A39E93"), danger = c("#DC2626"))
        3 -> Palette( // Grille Productivité v2.5 : indigo très sombre, violet, émeraude du jour
            bg = c("#110D24"), card = c("#1A1533"), cardAlt = c("#26213F"),
            text = c("#F3F4F6"), muted = c("#A7A3C4"),
            accent = c("#8B5CF6"), accent2 = c("#F59E0B"),
            onAccent = Color.WHITE, track = c("#26213F"), dark = true,
            border = c("#2E2752"), field = c("#201A3D"), disabled = c("#6E6A8F"), danger = c("#EF4444"))
        4 -> Palette( // Journal Minimal (beige)
            bg = c("#F3EDE2"), card = c("#FBF7EE"), cardAlt = c("#EFE6D6"),
            text = c("#2A251D"), muted = c("#7A6F5C"),
            accent = c("#A85B2A"), accent2 = c("#B45309"),
            onAccent = Color.WHITE, track = c("#E0D4BE"), dark = false,
            border = c("#E0D4BE"), field = c("#EFE6D6"), disabled = c("#A99B84"), danger = c("#C0392B"))
        else -> Palette( // 1 · Minimalisme Précis (défaut, sombre)
            bg = c("#111214"), card = c("#191B1F"), cardAlt = c("#202329"),
            text = c("#F3F4F6"), muted = c("#9CA3AF"),
            accent = c("#2EE6A6"), accent2 = c("#F59E0B"),
            onAccent = c("#0B0D0F"), track = c("#262A31"), dark = true,
            border = c("#262A31"), field = c("#202329"), disabled = c("#6B7280"), danger = c("#EF4444"))
    }
}
