package com.gestiopro.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.gestiopro.app.data.local.ModuleFeatureSettingsEntity
import java.time.LocalDateTime

/**
 * Centro de Control de preferencias existentes del negocio.
 * Gestiona visibilidad de módulos y modalidades predeterminadas sin modificar
 * registros, reglas operativas, cálculos ni navegación funcional.
 */
@Composable
fun PrimordiaSynSettingsCenter(
    profile: BusinessProfile,
    moduleSettings: ModuleFeatureSettingsEntity,
    onProfileChange: (BusinessProfile) -> String?,
    onModuleSettingsChange: (ModuleFeatureSettingsEntity) -> Unit,
    onPresetChange: (ModuleFeatureSettingsEntity, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var moduleSaveError by rememberSaveable { mutableStateOf<String?>(null) }
    var preferenceSaveError by rememberSaveable { mutableStateOf<String?>(null) }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "CENTRO DE CONTROL",
                color = Color(0xFF08DFFF),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "Activa solamente las herramientas que utiliza tu negocio. Tus registros se conservan.",
                color = Color(0xFFB9C9E8),
                style = MaterialTheme.typography.bodyMedium
            )
        }

        SettingsGroup(
            title = "MÓDULOS DEL NEGOCIO",
            description = "Activa los módulos que utiliza tu negocio y elige cómo organizar tus citas."
        ) {
            SettingsToggle(
                title = "Servicios",
                description = "Activa el catálogo de servicios para organizar y facturar servicios desde Ventas. Desactivarlo conserva su historial.",
                checked = moduleSettings.servicesEnabled,
                onCheckedChange = {
                    val nextAgendaMode = if (!it) "GENERAL" else moduleSettings.agendaMode
                    onModuleSettingsChange(moduleSettings.copy(
                        servicesEnabled = it,
                        agendaMode = nextAgendaMode,
                        updatedAt = LocalDateTime.now().toString()
                    ))
                }
            )
            SettingsToggle(
                title = "Agenda",
                description = "Activa o desactiva citas, compromisos y recordatorios. Desactivarla no elimina ningún registro.",
                checked = moduleSettings.agendaEnabled,
                onCheckedChange = {
                    onModuleSettingsChange(moduleSettings.copy(agendaEnabled = it, updatedAt = LocalDateTime.now().toString()))
                }
            )
            if (moduleSettings.agendaEnabled) {
                Text("¿Cómo deseas utilizar Agenda?", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                SettingsModeOption("Agenda independiente", "Citas, reuniones y compromisos sin depender del catálogo de servicios.", moduleSettings.agendaMode == "GENERAL") {
                    onModuleSettingsChange(moduleSettings.copy(agendaMode = "GENERAL", updatedAt = LocalDateTime.now().toString()))
                }
                if (moduleSettings.servicesEnabled) {
                    SettingsModeOption("Agenda de servicios", "Organiza citas vinculadas a los servicios de tu negocio.", moduleSettings.agendaMode == "SERVICES") {
                        onModuleSettingsChange(moduleSettings.copy(agendaMode = "SERVICES", updatedAt = LocalDateTime.now().toString()))
                    }
                } else {
                    SettingsInfoRow(
                        title = "Agenda de servicios no disponible",
                        description = "Activa primero el módulo Servicios para poder vincular citas con el catálogo de servicios."
                    )
                }
                if (moduleSettings.servicesEnabled) {
                    SettingsModeOption("Ambas modalidades", "Combina citas de servicios con reuniones, pendientes y compromisos generales.", moduleSettings.agendaMode == "BOTH") {
                        onModuleSettingsChange(moduleSettings.copy(agendaMode = "BOTH", updatedAt = LocalDateTime.now().toString()))
                    }
                }
            }
            SettingsToggle(
                title = "Producción propia",
                description = "Muestra u oculta el área de producción. Desactivarla no elimina recetas ni registros.",
                checked = profile.productionModuleEnabled,
                onCheckedChange = {
                    moduleSaveError = onProfileChange(profile.copy(productionModuleEnabled = it))
                }
            )
            if (moduleSaveError != null) {
                Text(
                    text = moduleSaveError.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            SettingsInfoRow(
                title = "Ventas, compras e inventario",
                description = "Permanecen disponibles para proteger las operaciones esenciales del negocio."
            )
            SettingsInfoRow(
                title = "Clientes, proveedores y finanzas",
                description = "Sus funciones actuales se mantienen sin cambios."
            )
        }

        SettingsGroup(
            title = "PERFILES PRECONFIGURADOS",
            description = "Aplica una configuración inicial según el tipo de negocio. Puedes ajustar cada módulo después."
        ) {
            SettingsPresetOption(
                title = "Comercio",
                description = "Ventas, compras e inventario. Mantiene disponibles clientes, proveedores y finanzas.",
                selected = !moduleSettings.servicesEnabled && !moduleSettings.agendaEnabled && !profile.productionModuleEnabled
            ) {
                onPresetChange(moduleSettings.copy(
                    servicesEnabled = false,
                    agendaEnabled = false,
                    agendaMode = "GENERAL",
                    updatedAt = LocalDateTime.now().toString()
                ), false)
            }
            SettingsPresetOption(
                title = "Servicios",
                description = "Activa el catálogo de servicios y la agenda vinculada a citas de servicios.",
                selected = moduleSettings.servicesEnabled && moduleSettings.agendaEnabled &&
                    moduleSettings.agendaMode == "SERVICES" && !profile.productionModuleEnabled
            ) {
                onPresetChange(moduleSettings.copy(
                    servicesEnabled = true,
                    agendaEnabled = true,
                    agendaMode = "SERVICES",
                    updatedAt = LocalDateTime.now().toString()
                ), false)
            }
            SettingsPresetOption(
                title = "Producción",
                description = "Activa Producción propia y conserva accesibles las operaciones esenciales.",
                selected = profile.productionModuleEnabled && !moduleSettings.servicesEnabled && !moduleSettings.agendaEnabled
            ) {
                onPresetChange(moduleSettings.copy(
                    servicesEnabled = false,
                    agendaEnabled = false,
                    agendaMode = "GENERAL",
                    updatedAt = LocalDateTime.now().toString()
                ), true)
            }
            SettingsPresetOption(
                title = "Negocio mixto",
                description = "Combina producción, servicios y agenda en ambas modalidades.",
                selected = profile.productionModuleEnabled && moduleSettings.servicesEnabled &&
                    moduleSettings.agendaEnabled && moduleSettings.agendaMode == "BOTH"
            ) {
                onPresetChange(moduleSettings.copy(
                    servicesEnabled = true,
                    agendaEnabled = true,
                    agendaMode = "BOTH",
                    updatedAt = LocalDateTime.now().toString()
                ), true)
            }
            Text(
                "Los perfiles no desactivan Ventas, Compras, Inventario, Clientes, Proveedores, Cuentas por cobrar/pagar, Gastos ni Reportes. Esos módulos sostienen operaciones relacionadas y sus historiales.",
                color = Color(0xFFFFD28A),
                style = MaterialTheme.typography.bodySmall
            )
        }

        SettingsGroup(
            title = "FORMAS DE TRABAJAR",
            description = "Define cómo comienzan las ventas y compras nuevas y cómo organizar las citas, sin bloquear otras modalidades."
        ) {
            Text("Modalidad predeterminada de Ventas", color = Color.White, style = MaterialTheme.typography.bodyLarge)
            SettingsModeOption("Buscar en catálogo", "Al abrir una venta nueva, comienza buscando productos por nombre o SKU.", profile.defaultSaleEntryMode == "CATALOG") {
                preferenceSaveError = onProfileChange(profile.copy(defaultSaleEntryMode = "CATALOG"))
            }
            SettingsModeOption("Escanear código de barras", "Al abrir una venta nueva, inicia con el lector. El catálogo seguirá disponible.", profile.defaultSaleEntryMode == "BARCODE") {
                preferenceSaveError = onProfileChange(profile.copy(defaultSaleEntryMode = "BARCODE"))
            }
            Text("Modalidad predeterminada de Compras", color = Color.White, style = MaterialTheme.typography.bodyLarge)
            SettingsModeOption("Entrada manual", "Al abrir una compra nueva, permite buscar y añadir productos manualmente.", profile.defaultPurchaseEntryMode == "MANUAL") {
                preferenceSaveError = onProfileChange(profile.copy(defaultPurchaseEntryMode = "MANUAL"))
            }
            SettingsModeOption("Escanear códigos de barras", "Al abrir una compra nueva, inicia con el lector de códigos. La entrada manual seguirá disponible.", profile.defaultPurchaseEntryMode == "BARCODE") {
                preferenceSaveError = onProfileChange(profile.copy(defaultPurchaseEntryMode = "BARCODE"))
            }
            if (preferenceSaveError != null) Text(preferenceSaveError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            SettingsInfoRow(
                title = "Ventas y compras",
                description = "Estas preferencias solo eligen cómo comienza cada formulario nuevo. Puedes cambiar de modalidad dentro de la operación."
            )
            SettingsInfoRow(
                title = "Búsqueda e inventario",
                description = "La búsqueda y las entradas de inventario continúan disponibles en sus pantallas habituales."
            )
        }

        SettingsGroup(
            title = "CUENTAS BANCARIAS",
            description = "Administra las cuentas que tus clientes utilizarán para pagar por transferencia. Esta configuración es independiente de los movimientos y saldos bancarios."
        ) {
            BankTransferAccountsSettings()
        }

        SettingsGroup(
            title = "SEGURIDAD DE TUS DATOS",
            description = "Protección del dispositivo, cifrado local y conservación de los respaldos."
        ) {
            SettingsInfoRow(
                title = "Bloqueo de la aplicación",
                description = "PrimordiaSyn exige un bloqueo seguro configurado en Android. Al iniciar la aplicación solicita autenticación biométrica o la credencial segura del dispositivo."
            )
            SettingsInfoRow(
                title = "Cifrado de la información",
                description = "La base de datos local utiliza SQLCipher y su clave queda protegida por Android Keystore. Los respaldos exportados se cifran con la contraseña que estableces."
            )
            SettingsInfoRow(
                title = "Datos y respaldos",
                description = "Los respaldos pueden conservar la base de datos, las fotografías de productos, el perfil del negocio y las preferencias de Servicios, Agenda y Producción. Personalizar módulos no elimina operaciones ni modifica saldos."
            )
            SettingsInfoRow(
                title = "Acceso a módulos",
                description = "Ocultar Servicios, Agenda o Producción no borra sus registros. El acceso también se comprueba en las rutas de la aplicación; los módulos esenciales permanecen disponibles."
            )
        }

        if (BuildConfig.DEBUG) {
            SettingsGroup(
                title = "CUENTA Y LICENCIA",
                description = "Identidad y activación de licencia de demostración en el entorno sandbox."
            ) {
                FirebaseDemoLicenseCard()
            }
        }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    description: String,
    content: @Composable () -> Unit
) {
    // Keep the main business controls visible while secondary groups start compact.
    // rememberSaveable preserves the user's choice through recomposition and rotation.
    var expanded by rememberSaveable(title) {
        mutableStateOf(title == "MÓDULOS DEL NEGOCIO")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1730)),
        border = BorderStroke(1.dp, Color(0xFF08DFFF).copy(alpha = if (expanded) 0.48f else 0.28f)),
        elevation = CardDefaults.cardElevation(defaultElevation = if (expanded) 8.dp else 4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF15506A), Color(0xFF102849), Color(0xFF111A38), Color(0xFF281D4B))
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val groupIcon = when (title) {
                    "MÓDULOS DEL NEGOCIO" -> Icons.Filled.Build
                    "FORMAS DE TRABAJAR" -> Icons.Filled.Settings
                    else -> Icons.Filled.Security
                }
                Box(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(listOf(Color(0xFF087EAC), Color(0xFF543A9B))),
                            RoundedCornerShape(12.dp)
                        )
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = groupIcon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(title, color = Color(0xFF08DFFF), style = MaterialTheme.typography.titleSmall)
                    Text(description, color = Color(0xFFB9C9E8), style = MaterialTheme.typography.bodySmall)
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Contraer sección" else "Expandir sección",
                    tint = Color(0xFF08DFFF)
                )
            }
            if (expanded) content()
        }
    }
}

@Composable
private fun SettingsToggle(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.bodyLarge)
            Text(description, color = Color(0xFFB9C9E8), style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF087FA8),
                checkedBorderColor = Color(0xFF08DFFF),
                uncheckedThumbColor = Color(0xFFB9C9E8),
                uncheckedTrackColor = Color(0xFF17294B),
                uncheckedBorderColor = Color(0xFF52749F)
            )
        )
    }
}

@Composable
private fun SettingsModeOption(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) Color(0xFF123D62) else Color(0xFF071226),
                RoundedCornerShape(13.dp)
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = Color(0xFF08DFFF),
                unselectedColor = Color(0xFF8098B8)
            )
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Text(description, color = Color(0xFFB9C9E8), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SettingsPresetOption(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) Color(0xFF123D62) else Color(0xFF071226),
                RoundedCornerShape(14.dp)
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(13.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = Color(0xFF08DFFF),
                unselectedColor = Color(0xFF8098B8)
            )
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(title, color = Color.White, style = MaterialTheme.typography.bodyLarge)
            Text(description, color = Color(0xFFB9C9E8), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SettingsInfoRow(title: String, description: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF071226), RoundedCornerShape(13.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        Text(description, color = Color(0xFFB9C9E8), style = MaterialTheme.typography.bodySmall)
    }
}
