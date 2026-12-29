package com.callannouncer.call_announcer

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.callannouncer.call_announcer.bridge.AliasHostApiImpl
import com.callannouncer.call_announcer.bridge.DiagnosticsHostApiImpl
import com.callannouncer.call_announcer.bridge.SetupActivityBridge
import com.callannouncer.call_announcer.bridge.SetupHostApiImpl
import com.callannouncer.call_announcer.bridge.SystemHostApiImpl
import com.callannouncer.call_announcer.bridge.VoiceSettingsHostApiImpl
import com.callannouncer.call_announcer.pigeons.AliasHostApi
import com.callannouncer.call_announcer.pigeons.DiagnosticsHostApi
import com.callannouncer.call_announcer.pigeons.FlutterError
import com.callannouncer.call_announcer.pigeons.PickedContact
import com.callannouncer.call_announcer.pigeons.SetupHostApi
import com.callannouncer.call_announcer.pigeons.SystemHostApi
import com.callannouncer.call_announcer.pigeons.VoiceSettingsHostApi
import com.callannouncer.call_announcer.service.HandsFreeGuardService
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class MainActivity : FlutterActivity(), SetupActivityBridge {

    private var pendingContactPick: CancellableContinuation<PickedContact?>? = null
    private var pendingRoleResult: CancellableContinuation<Boolean>? = null
    private var pendingPermResult: CancellableContinuation<Unit>? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val app = application as? CallAnnouncerApplication
            ?: throw IllegalStateException("CallAnnouncerApplication is not registered.")
        val messenger = flutterEngine.dartExecutor.binaryMessenger

        SystemHostApi.setUp(messenger, SystemHostApiImpl(applicationContext))
        AliasHostApi.setUp(
            messenger,
            AliasHostApiImpl(
                aliasRepository = app.container.aliasRepository,
                contactPickerLauncher = ::launchContactPicker,
            ),
        )
        SetupHostApi.setUp(
            messenger,
            SetupHostApiImpl(
                appContext = applicationContext,
                callStateMonitor = app.container.callStateMonitor,
                logger = app.container.logger,
                activityBridge = this,
            ),
        )
        VoiceSettingsHostApi.setUp(
            messenger,
            VoiceSettingsHostApiImpl(
                appContext = applicationContext,
                settingsRepository = app.container.settingsRepository,
                audioController = app.container.audioController,
                ttsEngine = app.container.ttsEngine,
                announcementCoordinator = app.container.announcementCoordinator,
                activityBridge = this,
            ),
        )
        DiagnosticsHostApi.setUp(
            messenger,
            DiagnosticsHostApiImpl(
                logger = app.container.logger,
                callEventDispatcher = app.container.callEventDispatcher,
            ),
        )
    }

    override fun cleanUpFlutterEngine(flutterEngine: FlutterEngine) {
        val messenger = flutterEngine.dartExecutor.binaryMessenger
        SystemHostApi.setUp(messenger, null)
        AliasHostApi.setUp(messenger, null)
        SetupHostApi.setUp(messenger, null)
        VoiceSettingsHostApi.setUp(messenger, null)
        DiagnosticsHostApi.setUp(messenger, null)
        super.cleanUpFlutterEngine(flutterEngine)
    }

    override fun onResume() {
        super.onResume()
        HandsFreeGuardService.resumeIfWanted(this)
    }

    override fun onDestroy() {
        pendingContactPick?.takeIf { it.isActive }?.resume(null)
        pendingContactPick = null
        pendingRoleResult?.takeIf { it.isActive }?.resume(false)
        pendingRoleResult = null
        pendingPermResult?.takeIf { it.isActive }?.resume(Unit)
        pendingPermResult = null
        super.onDestroy()
    }

    override suspend fun requestCallScreeningRole(): Boolean = withContext(Dispatchers.Main) {
        val roleManager = getSystemService(RoleManager::class.java)
            ?: return@withContext false
        if (roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
            return@withContext true
        }
        if (pendingRoleResult?.isActive == true) {
            return@withContext false
        }

        suspendCancellableCoroutine { continuation ->
            pendingRoleResult = continuation
            continuation.invokeOnCancellation {
                if (pendingRoleResult === continuation) {
                    pendingRoleResult = null
                }
            }
            val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(intent, REQUEST_CALL_SCREENING_ROLE)
            } catch (_: ActivityNotFoundException) {
                pendingRoleResult = null
                if (continuation.isActive) {
                    continuation.resume(false)
                }
            }
        }
    }

    override suspend fun requestPhase2Permissions() = withContext(Dispatchers.Main) {
        val missing = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            missing += Manifest.permission.READ_PHONE_STATE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            missing += Manifest.permission.POST_NOTIFICATIONS
        }
        if (missing.isEmpty() || pendingPermResult?.isActive == true) {
            return@withContext
        }

        suspendCancellableCoroutine { continuation ->
            pendingPermResult = continuation
            continuation.invokeOnCancellation {
                if (pendingPermResult === continuation) {
                    pendingPermResult = null
                }
            }
            ActivityCompat.requestPermissions(
                this@MainActivity,
                missing.toTypedArray(),
                REQUEST_PHASE2_PERMISSIONS,
            )
        }
    }

    override suspend fun requestMicrophonePermission() = withContext(Dispatchers.Main) {
        requestSinglePermission(Manifest.permission.RECORD_AUDIO, REQUEST_MIC_PERMISSION)
    }

    override suspend fun requestAnswerPhoneCallsPermission() = withContext(Dispatchers.Main) {
        requestSinglePermission(Manifest.permission.ANSWER_PHONE_CALLS, REQUEST_ANSWER_CALLS_PERMISSION)
    }

    private suspend fun requestSinglePermission(permission: String, requestCode: Int) {
        if (ContextCompat.checkSelfPermission(this@MainActivity, permission)
            == PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        if (pendingPermResult?.isActive == true) return

        suspendCancellableCoroutine { continuation ->
            pendingPermResult = continuation
            continuation.invokeOnCancellation {
                if (pendingPermResult === continuation) {
                    pendingPermResult = null
                }
            }
            ActivityCompat.requestPermissions(
                this@MainActivity,
                arrayOf(permission),
                requestCode,
            )
        }
    }

    override fun launchSettingsIntent(intent: Intent) {
        startActivity(intent)
    }

    /**
     * Launches the Android system Contact Picker for a single phone number.
     * Grants temporary URI access to the chosen row without requiring READ_CONTACTS.
     */
    private suspend fun launchContactPicker(): PickedContact? = withContext(Dispatchers.Main) {
        if (pendingContactPick?.isActive == true) {
            throw FlutterError("PICKER_BUSY", "Contact picker is already open.", null)
        }

        suspendCancellableCoroutine { continuation ->
            pendingContactPick = continuation
            continuation.invokeOnCancellation {
                if (pendingContactPick === continuation) {
                    pendingContactPick = null
                }
            }

            val intent = Intent(Intent.ACTION_PICK).apply {
                type = ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE
            }
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(intent, REQUEST_PICK_CONTACT)
            } catch (_: ActivityNotFoundException) {
                pendingContactPick = null
                if (continuation.isActive) {
                    continuation.resumeWithException(
                        FlutterError("NO_CONTACTS_APP", "No contacts app available to pick a number.", null),
                    )
                }
            }
        }
    }

    @Deprecated("FlutterActivity uses legacy onRequestPermissionsResult callback")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PHASE2_PERMISSIONS ||
            requestCode == REQUEST_MIC_PERMISSION ||
            requestCode == REQUEST_ANSWER_CALLS_PERMISSION
        ) {
            val cont = pendingPermResult
            pendingPermResult = null
            if (cont != null && cont.isActive) {
                cont.resume(Unit)
            }
        }
    }

    @Deprecated("FlutterActivity uses legacy onActivityResult callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)

        when (requestCode) {
            REQUEST_PICK_CONTACT -> {
                val continuation = pendingContactPick ?: return
                pendingContactPick = null
                if (!continuation.isActive) return
                if (resultCode != Activity.RESULT_OK) {
                    continuation.resume(null)
                    return
                }
                val contactUri: Uri? = data?.data
                continuation.resume(contactUri?.let(::queryPickedContact))
            }

            REQUEST_CALL_SCREENING_ROLE -> {
                val continuation = pendingRoleResult ?: return
                pendingRoleResult = null
                if (!continuation.isActive) return
                val roleManager = getSystemService(RoleManager::class.java)
                val held = roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
                continuation.resume(held)
            }
        }
    }

    private fun queryPickedContact(contactUri: Uri): PickedContact? {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        return try {
            contentResolver.query(contactUri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (numberIndex < 0) return@use null

                val phoneNumber = cursor.getString(numberIndex)?.trim().orEmpty()
                if (phoneNumber.isEmpty()) return@use null
                val displayName = if (nameIndex >= 0) {
                    cursor.getString(nameIndex)?.trim().orEmpty()
                } else {
                    ""
                }
                PickedContact(
                    displayName = displayName.ifEmpty { phoneNumber },
                    phoneNumber = phoneNumber,
                )
            }
        } catch (_: SecurityException) {
            null
        }
    }

    companion object {
        private const val REQUEST_PICK_CONTACT = 4101
        private const val REQUEST_CALL_SCREENING_ROLE = 4102
        private const val REQUEST_PHASE2_PERMISSIONS = 4103
        private const val REQUEST_MIC_PERMISSION = 4104
        private const val REQUEST_ANSWER_CALLS_PERMISSION = 4105
    }
}
