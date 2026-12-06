package org.unialarm.app.data.settings

import androidx.annotation.StringRes
import org.unialarm.app.R

internal data class PaletteSwatches(val background: Int, val surface: Int, val primary: Int, val accent: Int, val text: Int)

// Swatches from Paletadecolores.org plus the two UniAlarm seasonal palettes.
internal enum class AppearancePalette(
    @StringRes val label: Int,
    val light: PaletteSwatches,
    val dark: PaletteSwatches,
) {
    CLASSIC(
        R.string.appearance_classic,
        PaletteSwatches(0xFAFAFA, 0xF1F2F1, 0x27272A, 0x10B981, 0x0A0A0A),
        PaletteSwatches(0x161616, 0x242424, 0xE7E7EB, 0x41B585, 0xEEEEEF),
    ),
    GRAPHITE(
        R.string.palette_graphite,
        PaletteSwatches(0xFAFAFA, 0xF0F0F1, 0x18181B, 0x71717A, 0x09090B),
        PaletteSwatches(0x161616, 0x242424, 0xE7E7EC, 0xAAAAB2, 0xEEEEEF),
    ),
    WARM_STONE(
        R.string.palette_warm_stone,
        PaletteSwatches(0xFAF9F7, 0xEFEDE9, 0x44403C, 0xA8A29E, 0x1C1917),
        PaletteSwatches(0x161615, 0x242423, 0xECE7E2, 0xA7A29F, 0xEFEEED),
    ),
    BLUE_SLATE(
        R.string.palette_blue_slate,
        PaletteSwatches(0xF8FAFC, 0xEEF2F6, 0x334155, 0x64748B, 0x0F172A),
        PaletteSwatches(0x151618, 0x222427, 0xD8E9FF, 0x9DACC1, 0xEAEFF5),
    ),
    MONOCHROME(
        R.string.palette_monochrome,
        PaletteSwatches(0xFFFFFF, 0xF4F4F4, 0x000000, 0x8A8A8A, 0x111111),
        PaletteSwatches(0x161616, 0x242424, 0xE8E8E8, 0x8A8A8A, 0xEEEEEE),
    ),
    NEUTRAL_SAND(
        R.string.palette_neutral_sand,
        PaletteSwatches(0xFBF8F3, 0xF1ECE4, 0x5C534A, 0xC8BBA8, 0x2A2520),
        PaletteSwatches(0x171615, 0x252423, 0xF1E6DB, 0xC6BBAB, 0xF1EEEB),
    ),
    FOG_SAGE(
        R.string.palette_fog_sage,
        PaletteSwatches(0xF7F8F6, 0xECEEEA, 0x4B5548, 0xA3AE9C, 0x1D221C),
        PaletteSwatches(0x151615, 0x232423, 0xE0ECDC, 0xA4AD9E, 0xECEFEB),
    ),
    COAL_AMBER(
        R.string.palette_coal_amber,
        PaletteSwatches(0xF9F9F8, 0xEDEDEB, 0x262626, 0xD4A24C, 0x121212),
        PaletteSwatches(0x161616, 0x242424, 0xE8E8E8, 0xCEA45E, 0xEEEEEE),
    ),
    FINTECH(
        R.string.palette_fintech,
        PaletteSwatches(0xF7F9FC, 0xE3EAF5, 0x2563EB, 0x00C48C, 0x0B1B3F),
        PaletteSwatches(0x101622, 0x1C2434, 0x659FFF, 0x42C090, 0xDCEFFF),
    ),
    NEON_BANK(
        R.string.palette_neon_bank,
        PaletteSwatches(0xF4F6F5, 0xE2E8E5, 0x0E3B2E, 0x3BF2A0, 0x0B1512),
        PaletteSwatches(0x131716, 0x202523, 0x89AEA0, 0x64EDA8, 0xE6F2ED),
    ),
    CRYPTO(
        R.string.palette_crypto,
        PaletteSwatches(0xF8F7FD, 0xECE9FA, 0x5B3DF5, 0xFF9F1C, 0x17123A),
        PaletteSwatches(0x131424, 0x202236, 0x908DFF, 0xF5A448, 0xE6EBFF),
    ),
    ORANGE_DELIVERY(
        R.string.palette_orange_delivery,
        PaletteSwatches(0xFFFFFF, 0xFFF1E6, 0xE04E0C, 0xFF7A00, 0x1F1F1F),
        PaletteSwatches(0x1F120E, 0x301F1A, 0xF87B50, 0xF38339, 0xFFE4D7),
    ),
    FRESH_GREEN(
        R.string.palette_fresh_green,
        PaletteSwatches(0xFFFFFF, 0xEFF8E8, 0x2F8F3A, 0xA8D672, 0x1E3A1F),
        PaletteSwatches(0x111811, 0x1D271D, 0x6DBA71, 0xACD481, 0xDFF6DF),
    ),
    COFFEE(
        R.string.palette_coffee,
        PaletteSwatches(0xFBF7F2, 0xF1E6D8, 0x6F4E37, 0xD9A066, 0x2B1D14),
        PaletteSwatches(0x191513, 0x272320, 0xBD9D88, 0xD3A272, 0xF6ECE6),
    ),
    WELLNESS(
        R.string.palette_wellness,
        PaletteSwatches(0xF7FBFA, 0xDDF3EE, 0x2A7F75, 0x5CC8B0, 0x17363A),
        PaletteSwatches(0x111816, 0x1E2625, 0x71B3A9, 0x6EC5B0, 0xE0F3F0),
    ),
    LAVENDER(
        R.string.palette_lavender,
        PaletteSwatches(0xFBF9FF, 0xECE6FB, 0x8E7CD9, 0xC9BDF2, 0x3D3566),
        PaletteSwatches(0x16151D, 0x24222D, 0x8D7FCE, 0xC8BEEC, 0xEEEBFF),
    ),
    FITNESS(
        R.string.palette_fitness,
        PaletteSwatches(0xF5F5F5, 0xE8E8EA, 0x2B2D42, 0xC6FF00, 0x121318),
        PaletteSwatches(0x151618, 0x232427, 0xE2E6FF, 0xCBFC55, 0xEDEEF5),
    ),
    AZURE(
        R.string.palette_azure,
        PaletteSwatches(0xFFFFFF, 0xEAF5FC, 0x1E88C9, 0x7FD3F7, 0x0D2A3C),
        PaletteSwatches(0x10171D, 0x1C252D, 0x5FADE6, 0x8CD1F0, 0xDCF2FF),
    ),
    CLINIC_SOCIAL(
        R.string.palette_clinic_social,
        PaletteSwatches(0xFFF0F6, 0xFBDDEA, 0xC13584, 0xFF6FA5, 0x1C1530),
        PaletteSwatches(0x1E1217, 0x2F1E26, 0xEE75B2, 0xF47AA5, 0xFFE2F3),
    ),
    SEA_CHAT(
        R.string.palette_sea_chat,
        PaletteSwatches(0xF6FBFA, 0xE1F2EE, 0x128C7E, 0x25D366, 0x0B2622),
        PaletteSwatches(0x101816, 0x1C2625, 0x62B6A9, 0x4FCF74, 0xDDF4F0),
    ),
    CORAL_DATING(
        R.string.palette_coral_dating,
        PaletteSwatches(0xFFF7F5, 0xFFE3DC, 0xFF5A5F, 0xFFB4A2, 0x2D1716),
        PaletteSwatches(0x201211, 0x311E1D, 0xF26869, 0xF8B8A8, 0xFFE2DF),
    ),
    TASKS(
        R.string.palette_tasks,
        PaletteSwatches(0xFFFFFF, 0xF4F5F7, 0x0052CC, 0x36B37E, 0x172B4D),
        PaletteSwatches(0x101621, 0x1C2433, 0x63A2FF, 0x4FB082, 0xDCF0FF),
    ),
    YELLOW_NOTES(
        R.string.palette_yellow_notes,
        PaletteSwatches(0xFFFDF5, 0xFFF4CC, 0x3B3A36, 0xF5C518, 0x1F1E1B),
        PaletteSwatches(0x161616, 0x242423, 0xE9E8E3, 0xEFC74E, 0xEFEEED),
    ),
    INDIGO_CALENDAR(
        R.string.palette_indigo_calendar,
        PaletteSwatches(0xF8F9FE, 0xE8EBFA, 0x4353FF, 0x4FD1C5, 0x141A3C),
        PaletteSwatches(0x111524, 0x1D2336, 0x7595FF, 0x67CEC3, 0xDFEDFF),
    ),
    YELLOW_STUDY(
        R.string.palette_yellow_study,
        PaletteSwatches(0xFFFBEB, 0xFFE9A6, 0x3F51B5, 0xFFC107, 0x1E2445),
        PaletteSwatches(0x13161F, 0x202330, 0x869EF9, 0xF8C34A, 0xE5EEFF),
    ),
    RAINBOW(
        R.string.palette_rainbow,
        PaletteSwatches(0xFFFFFF, 0xFFF0F0, 0x7B4DFF, 0xFF8A3D, 0x2A2155),
        PaletteSwatches(0x151423, 0x232135, 0xA288FF, 0xF49155, 0xECE9FF),
    ),
    TRAVEL(
        R.string.palette_travel,
        PaletteSwatches(0xFFF9EF, 0xF4E1C1, 0x0E7C7B, 0xFFB36B, 0x0E3B40),
        PaletteSwatches(0x111817, 0x1D2626, 0x69B4B2, 0xF7B67B, 0xDFF3F3),
    ),
    NIGHT_MUSIC(
        R.string.palette_night_music,
        PaletteSwatches(0xF7F5FF, 0xECE7FF, 0x3A1C71, 0xFF2E93, 0x140B2B),
        PaletteSwatches(0x16151D, 0x24222D, 0xA896E7, 0xF24B93, 0xEFEBFF),
    ),
    RETRO(
        R.string.palette_retro,
        PaletteSwatches(0xF2F3F5, 0xE1E4EA, 0x1B1F3B, 0xB8F400, 0x0D1020),
        PaletteSwatches(0x151619, 0x232428, 0x9CA3C1, 0xBDF151, 0xECEEF8),
    ),
    PREMIUM_SHOP(
        R.string.palette_premium_shop,
        PaletteSwatches(0xFAF7F2, 0xE9E1D3, 0x2A2A2A, 0xC2A878, 0x0F0F0F),
        PaletteSwatches(0x161616, 0x242424, 0xE8E8E8, 0xBFA980, 0xEEEEEE),
    ),
    DUSTY_ROSE(
        R.string.palette_dusty_rose,
        PaletteSwatches(0xFFFAF9, 0xF6E3E0, 0x1E1A1D, 0xE8A5A0, 0x141113),
        PaletteSwatches(0x161616, 0x242424, 0xECE6EA, 0xE1A8A4, 0xEFEEEF),
    ),
    ELECTRIC_BLUE(
        R.string.palette_electric_blue,
        PaletteSwatches(0xF7F9FF, 0xE6EDFF, 0x1D4ED8, 0xFACC15, 0x0B1637),
        PaletteSwatches(0x101622, 0x1C2434, 0x699EFF, 0xF4CE4F, 0xDCEFFF),
    ),
    WINTER(
        R.string.appearance_winter,
        PaletteSwatches(0xF4FAFD, 0xE5F0F7, 0x00596B, 0x7962BB, 0x112D36),
        PaletteSwatches(0x0D1923, 0x172936, 0x9DE5EE, 0xCFBDFF, 0xD0F6FA),
    ),
    NEW_YEAR(
        R.string.appearance_new_year,
        PaletteSwatches(0xFFF8EE, 0xF5ECE2, 0x185945, 0xC05268, 0x183D32),
        PaletteSwatches(0x131D19, 0x202C26, 0xA1DEC0, 0xF0CB8B, 0xDBF5E6),
    ),
}
