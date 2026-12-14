package app.efai.feature.avatar

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.LocalEfAiExtras
import app.efai.core.designsystem.R
import app.efai.core.designsystem.SceneTopBar
import app.efai.core.designsystem.SectionTitle
import app.efai.core.scene.character.CharacterViewport
import app.efai.core.scene.character.CharacterViewportState
import app.efai.domain.character.Accessory
import app.efai.domain.character.BackpackStyle
import app.efai.domain.character.BootStyle
import app.efai.domain.character.CharacterGenerator
import app.efai.domain.character.CharacterPalette
import app.efai.domain.character.CharacterSpec
import app.efai.domain.character.CharacterType
import app.efai.domain.character.GloveStyle
import app.efai.domain.character.HelmetStyle
import app.efai.domain.character.LightPreset
import app.efai.domain.character.SuitMaterial
import app.efai.domain.character.SuitStyle
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.File
import java.util.UUID

class StudioViewModel(private val services: EfAiServices) : ViewModel() {
    val saved = services.characters.characters
    /** Id of the studio character currently shown as EfAi's avatar on the home scene. */
    val activeId = services.settings.settings
        .map { it.avatar.characterId }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)
    var spec by mutableStateOf<CharacterSpec?>(null)
        private set
    var triangles by mutableIntStateOf(0)

    fun init(defaultName: (Int) -> String) {
        if (spec != null) return
        viewModelScope.launch {
            val list = services.characters.load()
            spec = list.firstOrNull() ?: fresh(defaultName(1))
        }
    }

    private fun fresh(name: String) = CharacterGenerator.random(System.nanoTime(), UUID.randomUUID().toString(), name, System.currentTimeMillis())
        .copy(type = CharacterType.ASTRONAUT, primary = 0xFFF3F1EC, secondary = 0xFFD9A877, visor = 0xFFE7B45A, backpack = BackpackStyle.OXYGEN_TWIN, light = LightPreset.STUDIO)

    fun edit(f: (CharacterSpec) -> CharacterSpec) { spec = spec?.let(f) }
    fun select(s: CharacterSpec) { spec = s }
    fun newCharacter(name: String) { spec = fresh(name) }
    fun randomize() { spec = spec?.let { CharacterGenerator.random(System.nanoTime(), it.id, it.name, it.createdAt) } }

    fun save(thumb: android.graphics.Bitmap?, done: () -> Unit) {
        val s = spec ?: return
        viewModelScope.launch { services.characters.save(s, thumb); done() }
    }

    /** Saves the current character and makes it EfAi's visible avatar on the home scene. */
    fun useAsAvatar(thumb: android.graphics.Bitmap?, done: () -> Unit) {
        val s = spec ?: return
        viewModelScope.launch {
            services.characters.save(s, thumb)
            services.settings.update { it.copy(avatar = it.avatar.copy(characterId = s.id, visible = true, name = s.name)) }
            done()
        }
    }

    fun delete(s: CharacterSpec, defaultName: String) {
        viewModelScope.launch {
            services.characters.delete(s.id)
            if (activeId.value == s.id) services.settings.update { it.copy(avatar = it.avatar.copy(characterId = null)) }
            if (spec?.id == s.id) spec = services.characters.characters.value.firstOrNull() ?: fresh(defaultName)
        }
    }

    fun thumbnail(id: String): File = services.characters.thumbnailFile(id)

    /** Writes the GLB into the share cache and returns it (or null on failure). */
    fun export(cacheDir: File, done: (File?, Long) -> Unit) {
        val s = spec ?: return
        viewModelScope.launch {
            val safe = s.name.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.trim().ifBlank { "efai-character" }.replace(' ', '-')
            val file = File(File(cacheDir, "share").apply { mkdirs() }, "$safe.glb")
            val size = runCatching { services.characters.exportGlb(s, file) }.getOrNull()
            done(if (size != null) file else null, size ?: 0)
        }
    }
}

/**
 * The 3D character studio: a real mesh (built on the device from the spec), orbit/zoom camera,
 * live PBR preview, procedural generation, several saved characters and GLB export.
 */
@Composable
fun CharacterStudioScreen(services: EfAiServices, scene: BlackHoleSceneController, back: () -> Unit, shareFile: (File, String) -> Unit) {
    val vm: StudioViewModel = viewModel { StudioViewModel(services) }
    val context = LocalContext.current
    val resources = LocalResources.current
    val saved by vm.saved.collectAsStateWithLifecycle()
    val reduced = LocalEfAiExtras.current.reducedMotion
    var animate by rememberSaveable { mutableStateOf(!reduced) }
    val viewport = remember { CharacterViewportState() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<CharacterSpec?>(null) }
    var thumbsVersion by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val nameFor: (Int) -> String = { n -> resources.getString(R.string.studio_default_name, n) }
    val savedText = stringResource(R.string.studio_saved)
    val activeText = stringResource(R.string.studio_active)
    val failText = stringResource(R.string.studio_export_failed)

    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.COVERED); vm.init(nameFor) }
    LaunchedEffect(toast) { if (toast != null) { kotlinx.coroutines.delay(2500); toast = null } }

    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/gltf-binary")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        vm.export(context.cacheDir) { file, size ->
            scope.launch {
                val ok = file != null && withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null }.getOrDefault(false)
                }
                toast = if (ok) resources.getString(R.string.studio_exported, file!!.name, android.text.format.Formatter.formatShortFileSize(context, size)) else failText
            }
        }
    }

    val spec = vm.spec
    Column(Modifier.fillMaxSize().background(Color(0xFF03040B))) {
        SceneTopBar(stringResource(R.string.studio_title), onBack = back) {
            IconButton(onClick = { animate = !animate }) {
                Icon(if (animate) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(R.string.studio_animate))
            }
            IconButton(onClick = { viewport.resetCamera() }) { Icon(Icons.Filled.CenterFocusStrong, stringResource(R.string.studio_reset_camera)) }
        }
        if (spec == null) return@Column
        Box(Modifier.fillMaxWidth().weight(0.46f)) {
            CharacterViewport(
                spec = spec, animate = animate, state = viewport,
                modifier = Modifier.fillMaxSize().semantics { contentDescription = spec.name },
                onModel = { vm.triangles = it.triangleCount },
                onUnsupported = {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.studio_no_gles), color = EfAiColors.textMuted)
                    }
                },
            )
            Text(
                stringResource(R.string.studio_gestures), style = MaterialTheme.typography.labelSmall, color = EfAiColors.textMuted,
                modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp),
            )
            IconButton(onClick = { viewport.rotateBy(0.785f) }, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.Filled.Rotate90DegreesCw, stringResource(R.string.studio_rotate), tint = EfAiColors.textMuted)
            }
            toast?.let {
                Text(
                    it, modifier = Modifier.align(Alignment.TopCenter).padding(8.dp).clip(RoundedCornerShape(12.dp)).background(EfAiColors.panel).padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        GlassPanel(Modifier.fillMaxWidth().weight(0.54f), corner = 18.dp, padding = 0.dp, color = EfAiColors.panelSolid.copy(alpha = 0.97f)) {
            Text(
                stringResource(R.string.studio_honesty, vm.triangles.toString()),
                style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted,
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp),
            )
            // Saved characters.
            LazyRow(Modifier.fillMaxWidth().padding(top = 8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(60.dp).clickable(role = Role.Button) { vm.newCharacter(nameFor(saved.size + 1)) }) {
                        Box(Modifier.size(48.dp).clip(CircleShape).border(1.dp, EfAiColors.outline, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Add, null, tint = EfAiColors.gold)
                        }
                        Text(stringResource(R.string.studio_new), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
                items(saved, key = { it.id }) { c ->
                    SavedCharacter(c, c.id == spec.id, vm.thumbnail(c.id), thumbsVersion, onClick = { vm.select(c) }, onLongClick = { confirmDelete = c })
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = spec.name, onValueChange = { v -> vm.edit { it.copy(name = v.take(40)) } },
                    label = { Text(stringResource(R.string.studio_name)) }, singleLine = true, modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { vm.randomize() }) { Icon(Icons.Filled.Casino, stringResource(R.string.studio_random), tint = EfAiColors.gold) }
            }
            val tabs = listOf(R.string.studio_tab_type, R.string.studio_tab_suit, R.string.studio_tab_helmet, R.string.studio_tab_gear, R.string.studio_tab_pack, R.string.studio_tab_extras, R.string.studio_tab_light)
            PrimaryScrollableTabRow(selectedTabIndex = tab, containerColor = Color.Transparent, edgePadding = 8.dp) {
                tabs.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(t)) }) }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                StudioTab(tab, spec, vm::edit)
            }
            val activeId by vm.activeId.collectAsStateWithLifecycle()
            if (activeId == spec.id) {
                Text(
                    "✓ " + stringResource(R.string.studio_active), style = MaterialTheme.typography.labelLarge, color = EfAiColors.gold,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
            } else {
                Button(
                    onClick = { viewport.capture { bmp -> vm.useAsAvatar(bmp) { thumbsVersion++; toast = activeText } } },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 6.dp),
                ) { Text(stringResource(R.string.studio_use)) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).navigationBarsPadding(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    viewport.capture { bmp -> vm.save(bmp) { thumbsVersion++; toast = savedText } }
                }) { Text(stringResource(R.string.studio_save)) }
                OutlinedButton(onClick = {
                    vm.export(context.cacheDir) { file, _ -> if (file != null) shareFile(file, "model/gltf-binary") else toast = failText }
                }) { Text(stringResource(R.string.studio_export)) }
                TextButton(onClick = { saveAs.launch("${spec.name.ifBlank { "efai" }}.glb") }) {
                    Text(stringResource(R.string.studio_save_file), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    confirmDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.studio_delete)) },
            text = { Text(stringResource(R.string.studio_delete_confirm, c.name)) },
            confirmButton = { TextButton(onClick = { vm.delete(c, nameFor(1)); confirmDelete = null }) { Text(stringResource(R.string.studio_delete), color = EfAiColors.danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SavedCharacter(c: CharacterSpec, selected: Boolean, thumb: File, version: Int, onClick: () -> Unit, onLongClick: () -> Unit) {
    val bmp by produceState<android.graphics.Bitmap?>(null, c.id, version) {
        value = withContext(Dispatchers.IO) { if (thumb.exists()) BitmapFactory.decodeFile(thumb.path) else null }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(60.dp)
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick, onLongClickLabel = stringResource(R.string.studio_delete))
            .semantics { this.selected = selected },
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(EfAiColors.panelSolid)
                .border(if (selected) 2.dp else 1.dp, if (selected) EfAiColors.gold else EfAiColors.outline, CircleShape),
        ) {
            bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
        Text(c.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(items: List<T>, selected: (T) -> Boolean, label: @Composable (T) -> String, onPick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { v -> FilterChip(selected = selected(v), onClick = { onPick(v) }, label = { Text(label(v)) }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swatches(colors: List<Long>, selected: Long, onPick: (Long) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        colors.forEachIndexed { i, c ->
            val sel = c == selected
            val label = stringResource(R.string.studio_color, i + 1)
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                    .border(if (sel) 3.dp else 1.dp, if (sel) EfAiColors.gold else EfAiColors.outline, CircleShape)
                    .clickable(role = Role.RadioButton) { onPick(c) }
                    .semantics { contentDescription = label; this.selected = sel },
            )
        }
    }
}

@Composable
private fun StudioTab(tab: Int, s: CharacterSpec, edit: ((CharacterSpec) -> CharacterSpec) -> Unit) {
    Spacer(Modifier.height(4.dp))
    when (tab) {
        0 -> {
            SectionTitle(stringResource(R.string.studio_tab_type))
            Choices(CharacterType.entries, { it == s.type }, { stringResource(if (it == CharacterType.ASTRONAUT) R.string.type_astronaut else R.string.type_robot) }) { v -> edit { it.copy(type = v) } }
            SectionTitle(stringResource(R.string.studio_style))
            Choices(SuitStyle.entries, { it == s.suit }, { stringResource(when (it) { SuitStyle.CLASSIC -> R.string.suit_classic; SuitStyle.SLEEK -> R.string.suit_sleek; SuitStyle.HEAVY -> R.string.suit_heavy }) }) { v -> edit { it.copy(suit = v) } }
        }
        1 -> {
            SectionTitle(stringResource(R.string.studio_material))
            Choices(SuitMaterial.entries, { it == s.material }, {
                stringResource(when (it) { SuitMaterial.FABRIC -> R.string.mat_fabric; SuitMaterial.CERAMIC -> R.string.mat_ceramic; SuitMaterial.METAL -> R.string.mat_metal; SuitMaterial.CARBON -> R.string.mat_carbon })
            }) { v -> edit { it.copy(material = v) } }
            SectionTitle(stringResource(R.string.studio_primary))
            Swatches(CharacterPalette.SUIT, s.primary) { v -> edit { it.copy(primary = v) } }
            SectionTitle(stringResource(R.string.studio_secondary))
            Swatches(CharacterPalette.ACCENT, s.secondary) { v -> edit { it.copy(secondary = v) } }
        }
        2 -> {
            SectionTitle(stringResource(R.string.studio_tab_helmet))
            Choices(HelmetStyle.entries, { it == s.helmet }, {
                stringResource(when (it) { HelmetStyle.DOME -> R.string.helmet_dome; HelmetStyle.VISOR_BAND -> R.string.helmet_band; HelmetStyle.ANGULAR -> R.string.helmet_angular })
            }) { v -> edit { it.copy(helmet = v) } }
            SectionTitle(stringResource(R.string.studio_visor))
            Swatches(CharacterPalette.VISOR, s.visor) { v -> edit { it.copy(visor = v) } }
        }
        3 -> {
            SectionTitle(stringResource(R.string.studio_tab_gear))
            Choices(GloveStyle.entries, { it == s.gloves }, { stringResource(if (it == GloveStyle.STANDARD) R.string.glove_standard else R.string.glove_armored) }) { v -> edit { it.copy(gloves = v) } }
            Spacer(Modifier.height(6.dp))
            Choices(BootStyle.entries, { it == s.boots }, { stringResource(if (it == BootStyle.STANDARD) R.string.boot_standard else R.string.boot_magnetic) }) { v -> edit { it.copy(boots = v) } }
            SectionTitle(stringResource(R.string.studio_glove_color))
            Swatches(CharacterPalette.GEAR, s.gloveColor) { v -> edit { it.copy(gloveColor = v) } }
            SectionTitle(stringResource(R.string.studio_boot_color))
            Swatches(CharacterPalette.GEAR, s.bootColor) { v -> edit { it.copy(bootColor = v) } }
        }
        4 -> {
            SectionTitle(stringResource(R.string.studio_tab_pack))
            Choices(BackpackStyle.entries, { it == s.backpack }, {
                stringResource(when (it) { BackpackStyle.OXYGEN_TWIN -> R.string.pack_oxygen; BackpackStyle.JETPACK -> R.string.pack_jetpack; BackpackStyle.SCIENCE -> R.string.pack_science; BackpackStyle.NONE -> R.string.pack_none })
            }) { v -> edit { it.copy(backpack = v) } }
        }
        5 -> {
            SectionTitle(stringResource(R.string.studio_tab_extras))
            Choices(Accessory.entries, { it in s.accessories }, {
                stringResource(when (it) { Accessory.ANTENNA -> R.string.acc_antenna; Accessory.SHOULDER_LAMP -> R.string.acc_lamp; Accessory.MISSION_PATCH -> R.string.acc_patch; Accessory.TOOL_BELT -> R.string.acc_belt; Accessory.CHEST_LIGHTS -> R.string.acc_lights })
            }) { v -> edit { it.copy(accessories = if (v in it.accessories) it.accessories - v else it.accessories + v) } }
        }
        else -> {
            SectionTitle(stringResource(R.string.studio_tab_light))
            Choices(LightPreset.entries, { it == s.light }, {
                stringResource(when (it) { LightPreset.STUDIO -> R.string.light_studio; LightPreset.DISK_GLOW -> R.string.light_disk; LightPreset.COLD_SPACE -> R.string.light_cold; LightPreset.SUNRISE -> R.string.light_sunrise })
            }) { v -> edit { it.copy(light = v) } }
        }
    }
    Spacer(Modifier.height(12.dp))
}
