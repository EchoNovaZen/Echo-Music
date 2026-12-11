@file:OptIn(ExperimentalMaterial3Api::class)

package echo.music.iad1tya.ui.screens.settings

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import androidx.navigation.NavController
import com.yalantis.ucrop.UCrop
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AppIconTypeKey
import echo.music.iad1tya.constants.CustomAppIconPathKey
import echo.music.iad1tya.constants.CustomAppNameKey
import echo.music.iad1tya.constants.CustomShortcutIdKey
import echo.music.iad1tya.utils.AppIconType
import echo.music.iad1tya.utils.CustomLauncherShortcut
import echo.music.iad1tya.utils.IconUtils
import echo.music.iad1tya.utils.rememberEnumPreference
import echo.music.iad1tya.utils.rememberPreference
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AppIconSettingsScreen(
  navController: NavController,
  activity: Activity,
  snackbarHostState: SnackbarHostState,
) {
  val (appIconType, onAppIconTypeChange) =
    rememberEnumPreference(AppIconTypeKey, defaultValue = AppIconType.DEFAULT)
  val coroutineScope = rememberCoroutineScope()

  fun handleIconChange(iconType: AppIconType) {
    if (appIconType == iconType) return
    onAppIconTypeChange(iconType)
    IconUtils.setIcon(activity, iconType)
    coroutineScope.launch {
      val result =
        snackbarHostState.showSnackbar(
          message = "Icon updated, restart to apply",
          actionLabel = "Restart",
        )
      if (result == SnackbarResult.ActionPerformed) {
        val packageManager = activity.packageManager
        val intent = packageManager.getLaunchIntentForPackage(activity.packageName)
        if (intent != null) {
          val componentName = intent.component
          val mainIntent = android.content.Intent.makeRestartActivityTask(componentName)
          activity.startActivity(mainIntent)
          Runtime.getRuntime().exit(0)
        }
      }
    }
  }

  // --- Custom photo shortcut (pinned shortcut, not the real launcher icon) ---
  val context = LocalContext.current
  val (customAppName, onCustomAppNameChange) =
    rememberPreference(CustomAppNameKey, defaultValue = CustomLauncherShortcut.DEFAULT_SHORTCUT_NAME)
  val (customAppIconPath, onCustomAppIconPathChange) =
    rememberPreference(CustomAppIconPathKey, defaultValue = "")
  val (_, onCustomShortcutIdChange) =
    rememberPreference(CustomShortcutIdKey, defaultValue = "")
  var customIconBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var pendingCropDestUri by remember { mutableStateOf<Uri?>(null) }
  val isPinSupported = remember { CustomLauncherShortcut.isPinShortcutSupported(context) }

  LaunchedEffect(customAppIconPath) {
    customIconBitmap =
      withContext(Dispatchers.IO) {
        if (customAppIconPath.isBlank()) null
        else CustomLauncherShortcut.loadCustomIconBitmap(context)
      }
  }

  fun showCustomIconSnackbar(message: String) {
    coroutineScope.launch { snackbarHostState.showSnackbar(message) }
  }

  val cropLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
      if (res.resultCode == Activity.RESULT_OK) {
        val output = res.data?.let { UCrop.getOutput(it) } ?: pendingCropDestUri
        if (output != null) {
          coroutineScope.launch {
            val saved =
              withContext(Dispatchers.IO) {
                CustomLauncherShortcut.saveCustomIcon(context, output)
              }
            if (saved != null) {
              onCustomAppIconPathChange(saved.absolutePath)
              customIconBitmap =
                withContext(Dispatchers.IO) {
                  CustomLauncherShortcut.loadCustomIconBitmap(context)
                }
            } else {
              showCustomIconSnackbar("Could not save that photo")
            }
          }
        }
      }
    }

  val pickLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      uri?.let { sourceUri ->
        val destFile =
          File(context.cacheDir, "custom_icon_crop_${System.currentTimeMillis()}.jpg")
        val destUri =
          FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", destFile)
        pendingCropDestUri = destUri
        val options =
          UCrop.Options().apply {
            setCompressionFormat(Bitmap.CompressFormat.JPEG)
            setCompressionQuality(90)
            setHideBottomControls(true)
            setToolbarTitle("Crop app icon")
          }
        val intent =
          UCrop.of(sourceUri, destUri)
            .withAspectRatio(1f, 1f)
            .withOptions(options)
            .getIntent(context)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        cropLauncher.launch(intent)
      }
    }

  fun handlePinShortcut() {
    if (!isPinSupported) {
      showCustomIconSnackbar("Your launcher does not support pinned shortcuts")
      return
    }
    if (customIconBitmap == null) {
      showCustomIconSnackbar("Choose a photo first")
      return
    }
    when (CustomLauncherShortcut.pinShortcut(context, customAppName)) {
      CustomLauncherShortcut.PinResult.Requested -> {
        onCustomShortcutIdChange(CustomLauncherShortcut.CUSTOM_SHORTCUT_ID)
        showCustomIconSnackbar("Confirm on your home screen to add the shortcut")
      }
      CustomLauncherShortcut.PinResult.Unsupported ->
        showCustomIconSnackbar("Your launcher does not support pinned shortcuts")
      CustomLauncherShortcut.PinResult.NoIcon ->
        showCustomIconSnackbar("Choose a photo first")
      CustomLauncherShortcut.PinResult.Failed ->
        showCustomIconSnackbar("Could not pin the shortcut — try again")
    }
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.surface,
    topBar = {
      TopAppBar(
        title = { Text("App Icon", fontWeight = FontWeight.Bold) },
        navigationIcon = {
          IconButton(onClick = { navController.navigateUp() }) {
            Icon(painter = painterResource(R.drawable.arrow_back), contentDescription = "Back")
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
      )
    },
  ) { innerPadding ->
    val icons =
      listOf(
          AppIconOption(
            AppIconType.CRAFT,
            "Craft",
            "Craft icon by CR3TO_",
            R.mipmap.ic_launcher_craft,
          ),
          AppIconOption(
            AppIconType.SADIE,
            "Sadie Sink",
            "Sadie Sink on community demand",
            R.mipmap.ic_launcher_sadie,
          ),
          AppIconOption(
            AppIconType.BILLIE_EILISH,
            "Billie Eilish",
            "billie eilish suggested by Lalo salamanca",
            R.mipmap.billie_eilish_icon,
          ),
          AppIconOption(
            AppIconType.CAT,
            "Cat Icon",
            "A Pinkish cat-themed icon",
            R.mipmap.cat_icon,
          ),
          AppIconOption(
            AppIconType.CRAZY_BLUE,
            "Crazy Blue Icon",
            "A vibrant crazy blue icon",
            R.mipmap.crazy_blue_icon,
          ),
          AppIconOption(
            AppIconType.ECHO_CAT,
            "Echo Cat",
            "A playful cat by Alarp_Svc",
            R.mipmap.echo_cat_icon,
          ),
          AppIconOption(
            AppIconType.LEGACY,
            "Legacy Icon",
            "The OG Monochrome Icon",
            R.mipmap.legacy_icon,
          ),
          AppIconOption(
            AppIconType.DEFAULT,
            "New Icon",
            "The standard vibrant icon",
            R.mipmap.ic_launcher,
          ),
          AppIconOption(
            AppIconType.POOKIE,
            "Pookie Icon",
            "A Cute Pink icon",
            R.mipmap.pookie_icon,
          ),
          AppIconOption(
            AppIconType.SABRINA_CARPENTER,
            "Sabrina Carpenter",
            "Suggested by notdieinganymore",
            R.mipmap.ic_launcher_sabrina,
          ),
          AppIconOption(
            AppIconType.SABRINA_CARPENTER_2,
            "Sabrina Carpenter 2",
            "Suggested by Falvik",
            R.mipmap.ic_launcher_sabrina2,
          ),
          AppIconOption(
            AppIconType.SKY,
            "Sky Icon",
            "A beautiful sky-themed icon",
            R.mipmap.sky_icon,
          ),
          AppIconOption(
            AppIconType.NEON_GLASS,
            "Neon Glass",
            "A futuristic glowing neon glass icon",
            R.mipmap.ic_launcher_neon_glass,
          ),
          AppIconOption(
            AppIconType.MILLIE_BOBBY_BROWN,
            "Millie Bobby Brown",
            "Millie Bobby Brown on community demand",
            R.mipmap.ic_launcher_millie,
          ),
        )
        .sortedBy { it.title.lowercase() }

    Column(
      modifier =
        Modifier.fillMaxSize()
          .background(MaterialTheme.colorScheme.surface)
          .verticalScroll(rememberScrollState())
          .windowInsetsPadding(
            LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
          )
          .padding(innerPadding)
          .padding(horizontal = 16.dp),
    ) {
      Spacer(modifier = Modifier.height(8.dp))

      Text(
        text = "Choose your launcher icon",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 12.dp, start = 4.dp),
      )

      AppIconOptionList(
        options = icons,
        selected = appIconType,
        onClick = ::handleIconChange,
      )

      Spacer(modifier = Modifier.height(24.dp))

      // --- Launcher name (preset names only) ---
      Text(
        text = "Launcher name",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 4.dp, start = 4.dp),
      )
      Text(
        text =
          "Only names built into the app can rename the real launcher icon. " +
            "Choosing one uses the standard icon. For any other name, use the photo shortcut below.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 12.dp, start = 4.dp),
      )
      AppIconOptionList(
        options =
          listOf(
            AppIconOption(
              AppIconType.DEFAULT,
              "Echo Music",
              "The standard launcher name",
              R.mipmap.ic_launcher,
            ),
            AppIconOption(
              AppIconType.NAME_ECHO,
              "Echo",
              "Short launcher name",
              R.mipmap.ic_launcher,
            ),
            AppIconOption(
              AppIconType.NAME_MUSIC,
              "موسيقى",
              "Arabic launcher name",
              R.mipmap.ic_launcher,
            ),
          ),
        selected = appIconType,
        onClick = ::handleIconChange,
      )

      Spacer(modifier = Modifier.height(24.dp))

      // --- Custom photo shortcut (free photo + free name, home screen only) ---
      Text(
        text = "Custom photo shortcut",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 4.dp, start = 4.dp),
      )
      Text(
        text =
          "A photo cannot replace the real launcher icon on Android. This adds a second icon " +
            "on your home screen with your photo and any name you type. The original " +
            "Echo Music icon stays in the app drawer.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 12.dp, start = 4.dp),
      )
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            val defaultIconBitmap =
              remember {
                ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
                  ?.toBitmap(width = 192, height = 192)
                  ?.asImageBitmap()
              }
            val previewBitmap = customIconBitmap?.asImageBitmap() ?: defaultIconBitmap
            Box(
              modifier = Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)),
              contentAlignment = Alignment.Center,
            ) {
              if (previewBitmap != null) {
                Image(
                  bitmap = previewBitmap,
                  contentDescription = null,
                  modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
                )
              }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = if (customIconBitmap != null) "Your photo is ready" else "No photo chosen yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text =
                  if (customIconBitmap != null)
                    "This photo will be the shortcut icon."
                  else "Pick a photo from your gallery, then crop it square.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Spacer(modifier = Modifier.height(16.dp))

          OutlinedButton(
            onClick = {
              pickLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
              )
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(if (customIconBitmap != null) "Choose a different photo" else "Choose photo from gallery")
          }

          Spacer(modifier = Modifier.height(12.dp))

          OutlinedTextField(
            value = customAppName,
            onValueChange = { if (it.length <= CustomLauncherShortcut.SHORT_LABEL_MAX_LENGTH) onCustomAppNameChange(it) },
            label = { Text("Shortcut name") },
            supportingText = {
              if (customAppName.length > CustomLauncherShortcut.SHORT_LABEL_WARN_LENGTH) {
                Text("Long names may be cut off by the launcher (over 10 characters).")
              }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )

          Spacer(modifier = Modifier.height(12.dp))

          Button(
            onClick = ::handlePinShortcut,
            enabled = customIconBitmap != null && customAppName.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Pin to home screen")
          }

          if (customIconBitmap != null) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
              onClick = {
                coroutineScope.launch {
                  withContext(Dispatchers.IO) { CustomLauncherShortcut.deleteCustomIcon(context) }
                  onCustomAppIconPathChange("")
                  customIconBitmap = null
                }
              },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Remove photo")
            }
          }

          if (!isPinSupported) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text = "Your launcher does not support pinned shortcuts.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
      }

      Spacer(
        modifier =
          Modifier.windowInsetsPadding(
            LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
          ),
      )
      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

@Composable
fun AppIconOptionList(
  options: List<AppIconOption>,
  selected: AppIconType,
  onClick: (AppIconType) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    options.forEachIndexed { index, option ->
      val shape =
        when {
          options.size == 1 -> RoundedCornerShape(24.dp)
          index == 0 ->
            RoundedCornerShape(
              topStart = 24.dp,
              topEnd = 24.dp,
              bottomStart = 4.dp,
              bottomEnd = 4.dp,
            )
          index == options.size - 1 ->
            RoundedCornerShape(
              topStart = 4.dp,
              topEnd = 4.dp,
              bottomStart = 24.dp,
              bottomEnd = 24.dp,
            )
          else -> RoundedCornerShape(4.dp)
        }

      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        colors =
          CardDefaults.cardColors(
            containerColor =
              if (selected == option.type)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
              else MaterialTheme.colorScheme.surfaceContainerHigh,
          ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
      ) {
        AppIconRow(
          option = option,
          isSelected = (selected == option.type),
          onClick = { onClick(option.type) },
        )
      }

      if (index < options.size - 1) {
        Spacer(modifier = Modifier.height(2.dp))
      }
    }
  }
}

data class AppIconOption(
  val type: AppIconType,
  val title: String,
  val description: String,
  val iconRes: Int,
)

@Composable
fun AppIconRow(option: AppIconOption, isSelected: Boolean, onClick: () -> Unit) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 20.dp, vertical = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val context = LocalContext.current
    val bitmap =
      remember(option.iconRes) {
        val drawable = ContextCompat.getDrawable(context, option.iconRes)
        drawable?.toBitmap(width = 192, height = 192)?.asImageBitmap()
      }

    Box(
      modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)),
      contentAlignment = Alignment.Center,
    ) {
      if (bitmap != null) {
        Image(
          bitmap = bitmap,
          contentDescription = null,
          modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
        )
      }
    }

    Spacer(modifier = Modifier.width(20.dp))

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = option.title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = option.description,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    Spacer(modifier = Modifier.width(8.dp))
    RadioButton(selected = isSelected, onClick = onClick)
  }
}
