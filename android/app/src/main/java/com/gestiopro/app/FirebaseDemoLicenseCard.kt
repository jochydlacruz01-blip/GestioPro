package com.gestiopro.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.credentials.CredentialManager
import com.gestiopro.app.auth.FirebaseGoogleAuthenticator
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Firebase-only Demo identity and one-time license activation. */
@Composable
fun FirebaseDemoLicenseCard(
    modifier: Modifier = Modifier,
    showUi: Boolean = true,
    onLicenseActiveChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val activity = remember(context) { context.findActivity() }
    val configured = remember(context) {
        FirebaseApp.getApps(context).any { it.name == FirebaseApp.DEFAULT_APP_NAME }
    }
    val auth = remember(configured) {
        if (configured) runCatching { FirebaseAuth.getInstance() }.getOrNull() else null
    }
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val scope = rememberCoroutineScope()

    var user by remember(auth) { mutableStateOf<FirebaseUser?>(auth?.currentUser) }
    var licenseCode by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var entitlementStatus by remember { mutableStateOf<String?>(null) }
    var entitlementExpiry by remember { mutableStateOf<String?>(null) }
    var entitlementIsTrial by remember { mutableStateOf(false) }
    var entitlementDurationDays by remember { mutableStateOf<Int?>(null) }
    var entitlementRemainingDays by remember { mutableStateOf(0) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var resumeRefresh by remember { mutableStateOf(0) }

    DisposableEffect(activity) {
        val owner = activity as? androidx.lifecycle.LifecycleOwner
        if (owner == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) resumeRefresh++
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
    }

    DisposableEffect(auth) {
        if (auth == null) {
            onDispose { }
        } else {
            val listener = FirebaseAuth.AuthStateListener { user = it.currentUser }
            auth.addAuthStateListener(listener)
            onDispose { auth.removeAuthStateListener(listener) }
        }
    }

    suspend fun refreshEntitlement(uid: String, serverResult: Map<*, *>) {
        val snapshot = FirebaseFirestore.getInstance()
            .collection("demoEntitlements")
            .document(uid)
            .get(com.google.firebase.firestore.Source.SERVER)
            .awaitFirebaseTask()
        val expiry = snapshot.getTimestamp("expiresAt")?.toDate()
        // The callable evaluates expiry using Firebase server time. Never use the device clock
        // to decide whether the local application gate may open.
        val serverStatus = serverResult["status"] as? String
        val active = serverStatus == "ACTIVE"
        entitlementIsTrial = serverResult["source"] == "FIRST_SIGN_IN_TRIAL" ||
            snapshot.getString("source") == "FIRST_SIGN_IN_TRIAL"
        entitlementDurationDays = (serverResult["durationDays"] as? Number)?.toInt()
            ?: snapshot.getLong("durationDays")?.toInt()
        entitlementRemainingDays = if (active) {
            (serverResult["remainingDays"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
        } else 0
        entitlementStatus = if (active && entitlementIsTrial) "TRIAL_ACTIVE"
            else if (active) "ACTIVE"
            else if (serverStatus == "EXPIRED") "EXPIRED"
            else "NOT_ACTIVATED"
        entitlementExpiry = if (active && expiry != null) {
            SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(expiry)
        } else null
        onLicenseActiveChanged(active)
    }

    LaunchedEffect(user?.uid, configured, resumeRefresh) {
        onLicenseActiveChanged(false)
        entitlementStatus = null
        entitlementExpiry = null
        entitlementIsTrial = false
        entitlementDurationDays = null
        entitlementRemainingDays = 0
        val current = user
        if (configured && current != null) {
            try {
                val response = FirebaseFunctions.getInstance("us-central1")
                    .getHttpsCallable("startDemoTrial")
                    .call(emptyMap<String, Any>())
                    .awaitFirebaseTask()
                val serverResult = response.data as? Map<*, *>
                    ?: error("Firebase devolvió un estado de licencia no válido.")
                refreshEntitlement(current.uid, serverResult)
            } catch (error: Exception) {
                isError = true
                feedback = error.message ?: "No se pudo consultar el estado de la licencia."
                onLicenseActiveChanged(false)
            }
        } else {
            onLicenseActiveChanged(false)
        }
    }

    if (showUi) Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1B35)),
        border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.66f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 7.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(Color(0xFF15506A), Color(0xFF142849), Color(0xFF171D40), Color(0xFF2B1E4D))))
                .padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Cuenta y licencia", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "Al registrarte, Firebase inicia una prueba gratuita de 30 días. Después necesitarás una licencia válida.",
                    color = Color(0xFFBED0E9),
                    fontSize = 12.sp
                )
            }

            if (!configured || auth == null) {
                Text(
                    "Firebase aún no está configurado en esta instalación. Falta incorporar la configuración privada para el paquete ${context.packageName}.",
                    color = Color(0xFFFFD18A),
                    fontSize = 12.sp
                )
            } else if (user == null) {
                Button(
                    onClick = {
                        val clientIdResource = context.resources.getIdentifier(
                            "default_web_client_id", "string", context.packageName
                        )
                        if (activity == null || clientIdResource == 0) {
                            isError = true
                            feedback = "No se encontró la configuración OAuth de Google para esta app."
                        } else {
                            scope.launch {
                                busy = true
                                feedback = null
                                try {
                                    FirebaseGoogleAuthenticator(credentialManager, auth).signIn(
                                        activity,
                                        resources.getString(clientIdResource)
                                    )
                                    isError = false
                                    feedback = "Cuenta de Google conectada con Firebase."
                                } catch (error: Exception) {
                                    isError = true
                                    feedback = error.message ?: "No se pudo iniciar sesión con Google."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = 0.58f)),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF087FA8), contentColor = Color.White)
                ) {
                    if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                    else Text("Continuar con Google", color = Color.White, fontWeight = FontWeight.Bold)
                }
            } else {
                Text(
                    "Cuenta conectada: ${user?.email ?: user?.uid}",
                    color = Color(0xFFB9E9FF),
                    fontSize = 12.sp
                )
                when (entitlementStatus) {
                    "TRIAL_ACTIVE" -> {
                        Text(
                            "Prueba gratuita activa · ${entitlementDurationDays ?: 30} días",
                            color = Color(0xFF75E6B0),
                            fontWeight = FontWeight.Bold
                        )
                        Text("Días restantes: $entitlementRemainingDays", color = Color.White, fontSize = 13.sp)
                        if (entitlementExpiry != null) {
                            Text("La prueba vence: $entitlementExpiry", color = Color(0xFFBED0E9), fontSize = 12.sp)
                        }
                    }
                    "ACTIVE" -> {
                        Text("Licencia activa", color = Color(0xFF75E6B0), fontWeight = FontWeight.Bold)
                        if (entitlementExpiry != null) {
                            Text("Válida hasta: ${entitlementExpiry}", color = Color.White, fontSize = 12.sp)
                        }
                    }
                    "EXPIRED" -> Text(
                        if (entitlementIsTrial) {
                            "La prueba gratuita terminó. Para continuar, necesitarás una licencia válida."
                        } else {
                            "La licencia venció o dejó de estar activa. Para continuar, activa una licencia válida."
                        },
                        color = Color(0xFFFFB27A)
                    )
                    "NOT_ACTIVATED" -> Text("Esta cuenta todavía no tiene una licencia activa.", color = Color(0xFFFFD18A))
                    else -> Text("Consultando el estado de la licencia…", color = Color(0xFFBED0E9), fontSize = 12.sp)
                }

                OutlinedTextField(
                    value = licenseCode,
                    onValueChange = { licenseCode = it.uppercase(Locale.ROOT).take(64) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Código de activación") },
                    singleLine = true,
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF08DFFF),
                        unfocusedBorderColor = Color(0xFF496486),
                        focusedLabelColor = Color(0xFF08DFFF),
                        unfocusedLabelColor = Color(0xFFB9C9E8),
                        cursorColor = Color(0xFF08DFFF),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = Color(0xFF0A1730),
                        unfocusedContainerColor = Color(0xFF0A1730)
                    )
                )
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            feedback = null
                            try {
                                val result = FirebaseFunctions.getInstance("us-central1")
                                    .getHttpsCallable("activateDemoLicense")
                                    .call(mapOf("code" to licenseCode))
                                    .awaitFirebaseTask()
                                val data = result.data as? Map<*, *>
                                if (data?.get("status") != "ACTIVE") {
                                    error("Firebase no confirmó una licencia activa.")
                                }
                                refreshEntitlement(user!!.uid, data)
                                licenseCode = ""
                                isError = false
                                feedback = if (data?.get("alreadyActivated") == true) {
                                    "La licencia de esta cuenta ya estaba activada."
                                } else {
                                    "Licencia activada correctamente."
                                }
                            } catch (error: Exception) {
                                isError = true
                                feedback = error.message ?: "No se pudo activar la licencia."
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && licenseCode.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFF35E6B0).copy(alpha = 0.58f)),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF087F72), contentColor = Color.White)
                ) {
                    if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                    else Text("Activar licencia", color = Color.White, fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = {
                        auth.signOut()
                        onLicenseActiveChanged(false)
                        entitlementStatus = null
                        entitlementExpiry = null
                        feedback = "Sesión cerrada."
                    },
                    enabled = !busy,
                    modifier = Modifier.align(Alignment.End),
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF8EDFFF))
                ) {
                    Text("Cerrar sesión", color = Color(0xFF8EDFFF))
                }
            }

            if (feedback != null) {
                Text(
                    feedback.orEmpty(),
                    color = if (isError) Color(0xFFFFA4A4) else Color(0xFF8BE6C2),
                    fontSize = 12.sp
                )
            }
        }
    }
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitFirebaseTask(): T =
    suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { completed ->
            if (!continuation.isActive) return@addOnCompleteListener
            if (completed.isSuccessful) {
                continuation.resume(completed.result)
            } else {
                continuation.resumeWithException(
                    completed.exception ?: IllegalStateException("La solicitud Firebase no pudo completarse.")
                )
            }
        }
    }
