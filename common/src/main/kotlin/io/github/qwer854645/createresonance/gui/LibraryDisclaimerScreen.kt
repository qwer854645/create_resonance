package io.github.qwer854645.createresonance.gui

import com.simibubi.create.foundation.gui.AllIcons
import com.simibubi.create.foundation.gui.widget.IconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import io.github.qwer854645.createresonance.audio.bin.*
import io.github.qwer854645.createresonance.audio.process.ProcessLifecycleManager
import io.github.qwer854645.createresonance.config.ModConfigs
import io.github.qwer854645.createresonance.foundation.async.modLaunch
import io.github.qwer854645.createresonance.foundation.async.withMainContext
import io.github.qwer854645.createresonance.foundation.extension.drawCenteredString
import io.github.qwer854645.createresonance.foundation.extension.toMultilineFormattedCharSequence
import io.github.qwer854645.createresonance.foundation.locale.ModLang
import net.minecraft.ChatFormatting
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence

/**
 * yt-dlp / FFmpeg installer screen.
 *
 * FancyMenu:
 * - Screen id: `io.github.qwer854645.createresonance.gui.LibraryDisclaimerScreen`
 * - No-arg constructible for FancyMenu "Open Screen" actions
 * - Blank canvas: client `renderLibrarySetupDecorations=false` (buttons only)
 * - Action buttons use `create_resonance.gui.library_setup.*` translation keys
 */
class LibraryDisclaimerScreen
    @JvmOverloads
    constructor(
        private val parent: Screen? = Minecraft.getInstance().screen,
    ) : Screen(ModLang.translate("gui.library_setup.title").component()) {
    // Data classes for better organization
    private data class LibInfo(
        val name: String,
        val desc: String,
        val url: String,
    )

    private data class CardDimensions(
        val width: Int,
        val height: Int,
        val x: Int,
        val y: Int,
    ) {
        val left: Int get() = x - width / 2
        val right: Int get() = x + width / 2
        val top: Int get() = y
        val bottom: Int get() = y + height

        fun contains(
            mouseX: Int,
            mouseY: Int,
        ): Boolean = mouseX in left..right && mouseY in top..bottom
    }

    // UI State
    private enum class State { DISCLAIMER, STATUS, SKIPPED }

    private var currentState = State.DISCLAIMER
    private var initializedState = false
    private var manualScroll = 0
    private var manualMaxScroll = 0
    private var hoveredCardIndex: Int? = null
    private val cardDimensions = mutableListOf<CardDimensions>()

    // Track installation states to detect changes
    private var previousInstallationStates =
        mutableMapOf<BinStatusManager.LibraryType, BinStatusManager.InstallationStatus>()

    // Constants - centralized for easier theming
    private object Theme {
        const val CARD_BG = 0xFF242B2D.toInt()
        const val CARD_BG_HOVER = 0xFF303735.toInt()
        const val BORDER = 0xFF414743.toInt()
        const val BORDER_HOVER = 0xFFB69A64.toInt()
        const val ACCENT = 0xFFE0C18A.toInt()
        const val ACCENT_BRIGHT = 0xFFB69A64.toInt()
        const val HEADER = 0xFFA7C4A0.toInt()
        const val ERROR = 0x50FF0000
        const val INSTALLING = 0x5000AAFF
        const val WARNING = 0x50FF6600

        const val GREEN = 0xA7C4A0
        const val GREEN_LIGHT = 0xA7C4A0
        const val RED = 0xFF5555
        const val RED_LIGHT = 0xFF8888
        const val BLUE = 0xA7C6CB
        const val GRAY = 0xAAAAAA
        const val GRAY_LIGHT = 0xBBBBBB
        const val GRAY_DARK = 0x666666
        const val WHITE = 0xEEEEEE
    }

    private object Layout {
        const val BUTTON_WIDTH = 150
        const val BUTTON_HEIGHT = 20
        const val BUTTON_GAP = 8
        const val CARD_GAP = 10
        const val PADDING_TOP = 75
        const val PADDING_BOTTOM = 70
        const val TITLE_Y = 25
        const val SUBTITLE_Y = 55

        // Responsive card sizing
        fun getCardWidth(screenWidth: Int): Int = (screenWidth * 0.5f).toInt().coerceIn(280, 400)

        fun getCompactCardHeight(): Int = 50

        fun getExpandedCardHeight(): Int = 60
    }

    private val panelWidth: Int get() = (width - 24).coerceIn(1, 440)
    private val panelLeft: Int get() = (width - panelWidth) / 2
    private val panelHeight: Int get() = (height - 16).coerceIn(1, 268)
    private val panelTop: Int get() = (height - panelHeight) / 2
    private val footerY: Int get() = panelTop + panelHeight - 30
    private val descriptionLines get() = font.split(ModLang.translate("gui.library_setup.mod_description").component(), (panelWidth - 36).coerceAtLeast(1))
    private val subtitleY: Int get() = panelTop + 44 + descriptionLines.size * font.lineHeight
    private val infoLines get() = font.split(ModLang.translate("gui.library_setup.library_disclaimer_info").component(), (panelWidth - 36).coerceAtLeast(1))
    private val cardsTop: Int get() = subtitleY + 15 + infoLines.size * font.lineHeight + 12

    private val libraries =
        listOf(
            LibInfo(
                "yt-dlp",
                ModLang.translate("gui.library_setup.ytdlp_desc").component().getString(512),
                "https://github.com/yt-dlp/yt-dlp",
            ),
            LibInfo(
                "FFmpeg",
                ModLang.translate("gui.library_setup.ffmpeg_desc").component().getString(512),
                "https://ffmpeg.org/",
            ),
        )

    override fun init() {
        super.init()
        if (!initializedState) {
        currentState =
            when {
                BinStatusManager.areAllLibrariesInstalled() -> State.STATUS
                BinStatusManager.isAnyInstalling() -> State.STATUS
                BinStatusManager.isAnyInstalled() -> State.STATUS
                else -> State.DISCLAIMER
            }
        initializedState = true
        }
        rebuildWidgets()
    }

    override fun rebuildWidgets() {
        clearWidgets()
        cardDimensions.clear()

        when (currentState) {
            State.DISCLAIMER -> buildDisclaimerButtons()
            State.STATUS -> buildStatusButtons()
            State.SKIPPED -> buildSkippedButtons()
        }
    }

    // Simplified button building with common pattern extraction
    private fun buildDisclaimerButtons() {
        val cx = width / 2
        val bottomY = footerY

        addButtonPair(
            cx,
            bottomY,
            left =
                ButtonData(
                    ModLang
                        .translate("gui.library_setup.install_in_background_btn")
                        .component()
                         .withStyle(ChatFormatting.GOLD),
                ) { startBackgroundInstallation() },
            right =
                ButtonData(
                    ModLang.translate("gui.library_setup.manual_installation_btn").component(),
                ) {
                    ModConfigs.client.neverShowLibraryDisclaimer.set(true)
                    currentState = State.SKIPPED
                    rebuildWidgets()
                },
        )
    }

    private fun buildStatusButtons() {
        val cx = width / 2
        val bottomY = footerY
        val allInstalled = BinStatusManager.areAllLibrariesInstalled()
        val isInstalling = BinStatusManager.isAnyInstalling()

        // Add delete buttons for installed libraries
        addDeleteButtonsForLibraries()

        val showInstallButton = !allInstalled && !isInstalling

        if (showInstallButton) {
            val availableWidth = panelWidth - 32
            val buttonWidth = (availableWidth - Layout.BUTTON_GAP * 2) / 3

            val startX = cx - (buttonWidth * 3 + Layout.BUTTON_GAP * 2) / 2
            listOf(
                ModLang
                    .translate("gui.library_setup.install_missing_lib_btn")
                    .component()
                    .withStyle(ChatFormatting.GREEN) to { _: Button -> startBackgroundInstallation() },
                ModLang.translate("gui.library_setup.open_folder_btn").component() to { _: Button ->
                    BinStatusManager.ensureBinaryFolders()
                    Util.getPlatform().openFile(BinProvider.providersFolder)
                },
                ModLang.translate("gui.library_setup.go_back_btn").component() to { _: Button -> onClose() },
            ).forEachIndexed { i, (label, action) ->
                addRenderableWidget(
                    Button
                        .builder(label, action)
                        .bounds(
                            startX + i * (buttonWidth + Layout.BUTTON_GAP),
                            bottomY,
                            buttonWidth,
                            Layout.BUTTON_HEIGHT,
                        ).build(),
                )
            }
        } else {
            addButtonPair(
                cx,
                bottomY,
                left =
                    ButtonData(ModLang.translate("gui.library_setup.open_folder_btn").component()) {
                        BinStatusManager.ensureBinaryFolders()
                        Util.getPlatform().openFile(BinProvider.providersFolder)
                    },
                right = ButtonData(ModLang.translate("gui.library_setup.go_back_btn").component()) { onClose() },
            )
        }
    }

    private fun buildSkippedButtons() {
        val cx = width / 2
        val bottomY = footerY

        addButtonPair(
            cx,
            bottomY,
            left =
                ButtonData(
                    ModLang.translate("gui.library_setup.open_folder_btn").component(),
                ) {
                    BinStatusManager.ensureBinaryFolders()
                    Util.getPlatform().openFile(BinProvider.providersFolder)
                },
            right =
                ButtonData(
                    ModLang.translate("gui.library_setup.manual_disclaimer_accept_btn").component(),
                ) { onClose() },
        )
    }

    // Helper classes and methods for button creation
    private data class ButtonData(
        val label: Component,
        val action: (button: Button) -> Unit,
    )

    private fun addCenteredButton(
        label: Component,
        x: Int,
        y: Int,
        action: (button: Button) -> Unit,
    ) {
        addRenderableWidget(
            Button
                .builder(label, action)
                .bounds(x - Layout.BUTTON_WIDTH / 2, y, Layout.BUTTON_WIDTH, Layout.BUTTON_HEIGHT)
                .build(),
        )
    }

    private fun addButtonPair(
        x: Int,
        y: Int,
        left: ButtonData,
        right: ButtonData,
    ) {
        val buttonWidth = ((panelWidth - 32 - Layout.BUTTON_GAP) / 2).coerceAtMost(180)
        val totalWidth = buttonWidth * 2 + Layout.BUTTON_GAP
        val leftX = x - totalWidth / 2
        val rightX = leftX + buttonWidth + Layout.BUTTON_GAP

        addRenderableWidget(
            Button
                .builder(left.label, left.action)
                .bounds(leftX, y, buttonWidth, Layout.BUTTON_HEIGHT)
                .build(),
        )
        addRenderableWidget(
            Button
                .builder(right.label, right.action)
                .bounds(rightX, y, buttonWidth, Layout.BUTTON_HEIGHT)
                .build(),
        )
    }

    private fun addDeleteButtonsForLibraries() {
        if (!ModConfigs.client.renderLibrarySetupDecorations.get()) return

        val positions = calculateCardPositions()

        BinStatusManager.LibraryType.entries.forEachIndexed { index, library ->
            val isActuallyInstalled = BinStatusManager.isLibraryInstalled(library)
            val status = BinStatusManager.getStatus(library)

            if (isActuallyInstalled && !status.isInstalling && index < positions.size) {
                val pos = positions[index]
                val buttonSize = 16
                val paddingX = 8
                val paddingY = 8
                val buttonX = pos.right - buttonSize - paddingX
                val buttonY = pos.bottom - buttonSize - paddingY

                val deleteButton =
                    IconButton(buttonX, buttonY, AllIcons.I_CONFIG_DISCARD)
                        .withCallback<IconButton> {
                            deleteLibrary(library)
                        }.atZLevel<IconButton>(400f)
                        .apply {
                            setToolTip(
                                ModLang.translate("gui.library_setup.delete_library_tooltip").component(),
                            )
                        }

                addRenderableWidget(
                    deleteButton,
                )
            }
        }
    }

    private fun deleteLibrary(library: BinStatusManager.LibraryType) {
        modLaunch(Dispatchers.IO) {
            ProcessLifecycleManager.shutdownAll()

            val provider =
                when (library) {
                    BinStatusManager.LibraryType.YTDLP -> YTDLProvider
                    BinStatusManager.LibraryType.FFMPEG -> FFMPEGProvider
                }

            val dir = provider.directory

            if (dir.exists()) {
                repeat(5) {
                    if (dir.deleteRecursively() || !dir.exists()) {
                        return@repeat
                    }
                    delay(200)
                }
            }

            BinStatusManager.resetStatus(library)

            withMainContext {
                rebuildWidgets()
            }
        }
    }

    private fun startBackgroundInstallation() {
        BackgroundBinInstaller.startBackgroundInstallation()
        currentState = State.STATUS
        rebuildWidgets()
    }

    // Rendering
    override fun render(
        guiGraphics: GuiGraphics,
        mouseX: Int,
        mouseY: Int,
        partialTick: Float,
    ) {
        renderBackground(guiGraphics, mouseX, mouseY, partialTick)

        val drawDecorations = ModConfigs.client.renderLibrarySetupDecorations.get()
        if (drawDecorations) {
            guiGraphics.fillGradient(0, 0, width, height, 0xC0101619.toInt(), 0xE0101416.toInt())
            guiGraphics.fill(panelLeft + 3, panelTop + 4, panelLeft + panelWidth + 3, panelTop + panelHeight + 4, 0x60000000)
            guiGraphics.fill(panelLeft, panelTop, panelLeft + panelWidth, panelTop + panelHeight, 0xFF1B2124.toInt())
            guiGraphics.renderOutline(panelLeft, panelTop, panelWidth, panelHeight, Theme.BORDER)
            guiGraphics.fill(panelLeft + 1, panelTop + 1, panelLeft + panelWidth - 1, panelTop + 3, Theme.ACCENT_BRIGHT)
            guiGraphics.fill(panelLeft + 16, footerY - 9, panelLeft + panelWidth - 16, footerY - 8, Theme.BORDER)
            renderTitle(guiGraphics)

            when (currentState) {
                State.DISCLAIMER -> renderDisclaimer(guiGraphics, mouseX, mouseY)
                State.STATUS -> renderStatus(guiGraphics)
                State.SKIPPED -> renderSkipped(guiGraphics)
            }
        }

        renderables.forEach { it.render(guiGraphics, mouseX, mouseY, partialTick) }

        if (drawDecorations && currentState == State.DISCLAIMER) {
            hoveredCardIndex?.let { index ->
                if (index in libraries.indices) {
                    guiGraphics.renderTooltip(font, ModLang.translate("gui.library_setup.card_tooltip.click_to_open_site").component(), mouseX, mouseY)
                }
            }
        }
    }

    private fun renderTitle(gfx: GuiGraphics) {
        val titleScale = 1.25f
        val title = ModLang.translate("mod_display_name").component()
        gfx.pose().pushPose()
        gfx.pose().translate((panelLeft + 18).toDouble(), (panelTop + 16).toDouble(), 0.0)
        gfx.pose().scale(titleScale, titleScale, 1f)
        gfx.drawString(font, title, 0, 0, Theme.ACCENT, false)
        gfx.pose().popPose()

        descriptionLines.forEachIndexed { index, line ->
            gfx.drawString(font, line, panelLeft + 18, panelTop + 34 + index * font.lineHeight, Theme.GRAY, false)
        }
    }

    private fun renderDisclaimer(
        gfx: GuiGraphics,
        mouseX: Int,
        mouseY: Int,
    ) {
        val cx = width / 2

        // Subtitle
        val subtitleKey = "gui.library_setup.library_disclaimer_subtitle"

        gfx.drawCenteredString(
            font,
            ModLang.translate(subtitleKey).component(),
            cx,
            subtitleY,
            Theme.ACCENT,
            400,
        )

        // Info text
        val infoKey = "gui.library_setup.library_disclaimer_info"

        renderWrappedText(gfx, ModLang.translate(infoKey).component(), cx, subtitleY + 15, panelWidth - 36, Theme.GRAY)

        // Library cards
        renderDisclaimerCards(gfx, cx, mouseX, mouseY)
    }

    private fun renderDisclaimerCards(
        gfx: GuiGraphics,
        cx: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        cardDimensions.clear()
        val cardWidth = panelWidth - 32
        val cardHeight = ((footerY - 18 - cardsTop - Layout.CARD_GAP) / 2).coerceIn(20, 56)
        var currentY = cardsTop

        hoveredCardIndex = null

        libraries.forEachIndexed { index, lib ->
            val dims = CardDimensions(cardWidth, cardHeight, cx, currentY)
            cardDimensions.add(dims)

            val isHovered = dims.contains(mouseX, mouseY)
            if (isHovered) hoveredCardIndex = index

            // Card background
            gfx.fill(
                dims.left,
                dims.top,
                dims.right,
                dims.bottom,
                if (isHovered) Theme.CARD_BG_HOVER else Theme.CARD_BG,
            )

            // Top accent
            gfx.fill(dims.left, dims.top, dims.left + 2, dims.bottom, Theme.ACCENT_BRIGHT)

            // Border
            gfx.renderOutline(
                dims.left,
                dims.top,
                dims.width,
                dims.height,
                if (isHovered) Theme.BORDER_HOVER else Theme.BORDER,
            )

            // Library name
            val nameText = lib.name
            val textY = dims.top + 8
            gfx.drawString(font, nameText, dims.left + 10, textY, Theme.ACCENT, false)
            font.split(Component.literal(lib.desc), dims.width - 24).take(if (cardHeight >= 48) 2 else if (cardHeight >= 34) 1 else 0).forEachIndexed { lineIndex, line ->
                gfx.drawString(font, line, dims.left + 10, textY + 14 + lineIndex * font.lineHeight, Theme.GRAY_LIGHT, false)
            }

            currentY += cardHeight + Layout.CARD_GAP
        }
    }

    private fun renderLibraryTooltip(
        gfx: GuiGraphics,
        lib: LibInfo,
        screenCenterX: Int,
        screenCenterY: Int,
    ) {
        gfx.pose().pushPose()
        gfx.pose().translate(0.0, 0.0, 300.0)

        val tooltipWidth = 320
        val padding = 10
        val maxDescWidth = tooltipWidth - (padding * 2)

        val wrappedDesc = font.split(Component.literal(lib.desc), maxDescWidth)
        val tooltipHeight =
            padding + font.lineHeight + 4 + (wrappedDesc.size * font.lineHeight) +
                    4 + font.lineHeight + 4 + font.lineHeight + padding

        val tooltipX = screenCenterX - tooltipWidth / 2
        val tooltipY = screenCenterY - tooltipHeight / 2 - 20

        // Background
        gfx.fill(
            tooltipX,
            tooltipY,
            tooltipX + tooltipWidth,
            tooltipY + tooltipHeight,
            0xFF151515.toInt(),
        )
        gfx.renderOutline(tooltipX, tooltipY, tooltipWidth, tooltipHeight, Theme.BORDER_HOVER)
        gfx.fill(tooltipX, tooltipY, tooltipX + tooltipWidth, tooltipY + 2, Theme.ACCENT_BRIGHT)

        var textY = tooltipY + padding

        // Content
        gfx.drawString(font, lib.name, tooltipX + padding, textY, Theme.ACCENT, false)
        textY += font.lineHeight + 4

        wrappedDesc.forEach { line ->
            gfx.drawString(font, line, tooltipX + padding, textY, 0xCCCCCC, false)
            textY += font.lineHeight
        }
        textY += 4

        gfx.drawString(font, lib.url, tooltipX + padding, textY, 0x5599FF, false)
        textY += font.lineHeight + 4

        val hintText = ModLang.translate("gui.library_setup.card_tooltip.click_to_open_site").component().getString(128)
        gfx.drawString(font, hintText, tooltipX + padding, textY, 0xCCCCCC, false)
        gfx.pose().popPose()
    }

    private fun renderStatus(gfx: GuiGraphics) {
        val cx = width / 2
        val allInstalled = BinStatusManager.areAllLibrariesInstalled()
        val isInstalling = BinStatusManager.isAnyInstalling()

        val (subtitleText, subtitleColor) =
            when {
                allInstalled -> {
                    ModLang
                        .translate("gui.library_setup.status.all_lib_installed")
                        .component()
                        .getString(128) to Theme.HEADER
                }

                isInstalling -> {
                    ModLang.translate("gui.library_setup.status.installing_lib").component().getString(128) to
                            Theme.ACCENT_BRIGHT
                }

                else -> {
                    ModLang
                        .translate("gui.library_setup.status.lib_are_missing")
                        .component()
                        .getString(128) to Theme.ACCENT
                }
            }

        renderWrappedText(gfx, Component.literal(subtitleText), cx, subtitleY, panelWidth - 36, subtitleColor)
        renderLibraryCards(gfx, cx)
    }

    private fun calculateCardPositions(): List<CardDimensions> {
        val cx = width / 2
        val cardWidth = panelWidth - 32
        val positions = mutableListOf<CardDimensions>()

        var totalHeight = 0
        val heights =
            BinStatusManager.LibraryType.entries.map {
                val availableCardHeight = ((footerY - 18 - cardsTop - Layout.CARD_GAP) / 2).coerceIn(32, 60)
                availableCardHeight.also { totalHeight += it }
            }
        totalHeight += Layout.CARD_GAP * (heights.size - 1)

        val availableHeight = footerY - 18 - cardsTop
        var currentY =
            if (totalHeight < availableHeight) {
                cardsTop + (availableHeight - totalHeight) / 2
            } else {
                cardsTop
            }

        heights.forEach { cardHeight ->
            positions.add(CardDimensions(cardWidth, cardHeight, cx, currentY))
            currentY += cardHeight + Layout.CARD_GAP
        }

        return positions
    }

    private fun renderLibraryCards(
        gfx: GuiGraphics,
        cx: Int,
    ) {
        val positions = calculateCardPositions()

        BinStatusManager.LibraryType.entries.forEachIndexed { index, library ->
            if (index >= positions.size) return@forEachIndexed

            val pos = positions[index]
            val status = BinStatusManager.getStatus(library)

            renderLibraryCard(gfx, pos, library, status)
        }
    }

    private fun renderLibraryCard(
        gfx: GuiGraphics,
        dims: CardDimensions,
        library: BinStatusManager.LibraryType,
        status: BinStatusManager.InstallationStatus,
    ) {
        // Background
        gfx.fill(dims.left, dims.top, dims.right, dims.bottom, Theme.CARD_BG)

        // Top accent
        val accentColor =
            when {
                status.isComplete -> 0xFFA7C4A0.toInt()
                status.isFailed -> 0xFFFF5555.toInt()
                status.isInstalling -> Theme.ACCENT_BRIGHT
                else -> Theme.ACCENT
            }
        gfx.fill(dims.left, dims.top, dims.left + 2, dims.bottom, accentColor)

        // Border
        gfx.renderOutline(dims.left, dims.top, dims.width, dims.height, Theme.BORDER)

        // Library name
        val nameColor =
            when {
                status.isComplete -> Theme.GREEN
                status.isFailed -> Theme.RED
                status.isInstalling -> Theme.BLUE
                else -> Theme.ACCENT
            }
        gfx.drawString(font, library.displayName, dims.left + 12, dims.top + 8, nameColor, false)

        // Status text
        val statusText = formatStatus(status.status)
        gfx.drawString(font, statusText, dims.right - font.width(statusText) - 12, dims.top + 8, Theme.WHITE, false)

        if (library == BinStatusManager.LibraryType.FFMPEG &&
            status.isComplete &&
            FFMPEGProvider.ffprobePath == null
        ) {
            val warnText = ModLang.translate("gui.library_setup.status.ffprobe_missing").component()
            val warnX = dims.left + 12
            val warnY = dims.top + dims.height - font.lineHeight - 5
            gfx.drawString(font, "⚠ ${warnText.string}", warnX, warnY, 0xFFAA00, false)
        }

        // Progress or message
        if (status.isInstalling || (status.progress > 0 && !status.isComplete)) {
            renderProgressBar(gfx, dims, status)
        } else {
            renderStatusMessage(gfx, dims, status)
        }
    }

    private fun renderProgressBar(
        gfx: GuiGraphics,
        dims: CardDimensions,
        status: BinStatusManager.InstallationStatus,
    ) {
        val barW = dims.width - 50
        val barH = 6
        val barX = dims.x - barW / 2
        val barY = dims.top + 23

        // Background
        gfx.fill(barX, barY, barX + barW, barY + barH, 0xFF222222.toInt())

        // Fill
        val fillW = (barW * status.progress.coerceIn(0f, 1f)).toInt()
        if (fillW > 0) {
            gfx.fill(barX, barY, barX + fillW, barY + barH, Theme.ACCENT_BRIGHT)
        }

        // Border
        gfx.renderOutline(barX - 1, barY - 1, barW + 2, barH + 2, Theme.GRAY_DARK)

        // Progress text
        val progressText =
            if (status.speed.isNotEmpty()) {
                "${(status.progress * 100).toInt()}% • ${status.speed}"
            } else {
                "${(status.progress * 100).toInt()}%"
            }
        if (dims.height >= 48) {
            gfx.drawString(font, progressText, dims.x - font.width(progressText) / 2, barY + 10, Theme.GRAY_LIGHT, false)
        }
    }

    private fun renderStatusMessage(
        gfx: GuiGraphics,
        dims: CardDimensions,
        status: BinStatusManager.InstallationStatus,
    ) {
        val (message, color) =
            when {
                status.isComplete -> {
                    ModLang
                        .translate("gui.library_setup.status.lib_ready_to_use")
                        .component()
                        .getString(128) to Theme.GREEN_LIGHT
                }

                status.isFailed -> {
                    ModLang
                        .translate("gui.library_setup.status.lib_failed_to_install")
                        .component()
                        .getString(128) to Theme.RED_LIGHT
                }

                else -> {
                    ModLang
                        .translate("gui.library_setup.status.lib_waiting_to_install")
                        .component()
                        .getString(128) to Theme.GRAY_LIGHT
                }
            }

        val messageY = dims.top + 8 + font.lineHeight + 3
        gfx.drawString(font, message, dims.x - font.width(message) / 2, messageY, color, false)
    }

    private fun renderSkipped(gfx: GuiGraphics) {
        val cx = width / 2
        val boxW = panelWidth - 32
        val topY = subtitleY
        val maxTextWidth = boxW - 40
        val padding = 12

        val notice =
            ModLang
                .translate("gui.library_setup.manual_install")
                .component()
                .toMultilineFormattedCharSequence(font, maxTextWidth)

        val boxH = padding + font.lineHeight + padding + (notice.size * font.lineHeight) + 5 + padding

        // Background
        gfx.fill(cx - boxW / 2, topY, cx + boxW / 2, minOf(topY + boxH, footerY - 18), Theme.CARD_BG)
        gfx.fill(cx - boxW / 2, topY, cx - boxW / 2 + 2, minOf(topY + boxH, footerY - 18), Theme.ACCENT_BRIGHT)

        // Title
        val title =
            ModLang
                .translate("gui.library_setup.manual_install_title")
                .component()
                .withStyle(ChatFormatting.BOLD)
        gfx.drawString(font, title, cx - font.width(title) / 2, topY + padding, Theme.ACCENT, false)

        val textTop = topY + padding + font.lineHeight + padding
        val textBottom = footerY - 20
        manualMaxScroll = (textTop + notice.size * font.lineHeight - textBottom).coerceAtLeast(0)
        manualScroll = manualScroll.coerceIn(0, manualMaxScroll)
        gfx.enableScissor(cx - boxW / 2 + padding, textTop, cx + boxW / 2 - padding, textBottom)
        var textY = textTop - manualScroll
        notice.forEach { line ->
            if (line != FormattedCharSequence.EMPTY) {
                gfx.drawString(font, line, cx - font.width(line) / 2, textY, 0xDDDDDD, false)
            }
            textY += font.lineHeight
        }
        gfx.disableScissor()
        if (manualMaxScroll > 0) {
            val trackHeight = (textBottom - textTop).coerceAtLeast(1)
            val thumbHeight = (trackHeight * trackHeight / (trackHeight + manualMaxScroll)).coerceAtLeast(8)
            val thumbY = textTop + (trackHeight - thumbHeight) * manualScroll / manualMaxScroll
            gfx.fill(cx + boxW / 2 - 5, thumbY, cx + boxW / 2 - 3, thumbY + thumbHeight, Theme.ACCENT_BRIGHT)
        }
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (ModConfigs.client.renderLibrarySetupDecorations.get() && currentState == State.SKIPPED && manualMaxScroll > 0 &&
            mouseX >= panelLeft && mouseX <= panelLeft + panelWidth && mouseY >= subtitleY && mouseY < footerY - 9
        ) {
            manualScroll = (manualScroll - (scrollY * 18).toInt()).coerceIn(0, manualMaxScroll)
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    // Helper method for wrapped text
    private fun renderWrappedText(
        gfx: GuiGraphics,
        text: Component,
        cx: Int,
        startY: Int,
        maxWidth: Int,
        color: Int,
    ) {
        font.split(text, maxWidth).forEachIndexed { index, line ->
            gfx.drawCenteredString(font, line, cx, startY + index * font.lineHeight, color)
        }
    }

    override fun mouseClicked(
        mouseX: Double,
        mouseY: Double,
        button: Int,
    ): Boolean {
        if (ModConfigs.client.renderLibrarySetupDecorations.get() && currentState == State.DISCLAIMER && button == 0) {
            cardDimensions.indexOfFirst { it.contains(mouseX.toInt(), mouseY.toInt()) }.takeIf { it >= 0 }?.let { index ->
                if (index in libraries.indices) {
                    Util.getPlatform().openUri(libraries[index].url)
                    return true
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun onClose() {
        minecraft?.setScreen(parent ?: TitleScreen())
    }

    override fun isPauseScreen(): Boolean = true

    private fun formatStatus(status: BinStatusManager.Status): String =
        when (status) {
            BinStatusManager.Status.PENDING -> "gui.library_setup.status.single_lib.pending"
            BinStatusManager.Status.NOT_INSTALLED -> "gui.library_setup.status.single_lib.not_installed"
            BinStatusManager.Status.DOWNLOADING -> "gui.library_setup.status.single_lib.downloading"
            BinStatusManager.Status.EXTRACTING -> "gui.library_setup.status.single_lib.extracting"
            BinStatusManager.Status.INSTALLED -> "gui.library_setup.status.single_lib.installed"
            BinStatusManager.Status.ALREADY_INSTALLED -> "gui.library_setup.status.single_lib.already_installed"
            BinStatusManager.Status.FAILED -> "gui.library_setup.status.single_lib.failed"
            BinStatusManager.Status.ERROR -> "gui.library_setup.status.single_lib.error"
        }.let { ModLang.translate(it).component().getString(128) }

    override fun tick() {
        super.tick()
        if (currentState == State.STATUS) {
            // Check if any installation state has changed
            var stateChanged = false

            BinStatusManager.LibraryType.entries.forEach { library ->
                val currentStatus = BinStatusManager.getStatus(library)
                val previousStatus = previousInstallationStates[library]

                // Detect state changes
                if (previousStatus == null ||
                    previousStatus.status != currentStatus.status ||
                    previousStatus.isInstalling != currentStatus.isInstalling ||
                    previousStatus.isComplete != currentStatus.isComplete
                ) {
                    stateChanged = true
                }

                previousInstallationStates[library] = currentStatus
            }

            // Rebuild if state changed or if widgets are empty or if installing
            if (stateChanged || children().isEmpty()) {
                rebuildWidgets()
            }
        }
    }
}
