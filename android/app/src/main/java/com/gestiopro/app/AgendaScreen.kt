package com.gestiopro.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gestiopro.app.data.local.AppointmentEntity
import com.gestiopro.app.data.local.BusinessNoteEntity
import com.gestiopro.app.data.local.CustomerEntity
import com.gestiopro.app.data.local.ServiceEntity
import com.gestiopro.app.data.local.GestionProDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

@Composable
internal fun AgendaScreen(dao: GestionProDao, refreshKey: Int, agendaMode: String, servicesEnabled: Boolean, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    val formatter = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm") }
    var appointments by remember { mutableStateOf(emptyList<AppointmentEntity>()) }
    var customers by remember { mutableStateOf(emptyList<CustomerEntity>()) }
    var services by remember { mutableStateOf(emptyList<ServiceEntity>()) }
    var businessNotes by remember { mutableStateOf(emptyList<BusinessNoteEntity>()) }
    var noteTitle by remember { mutableStateOf("") }
    var noteContent by remember { mutableStateOf("") }
    var noteReminderAt by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var dateTime by remember { mutableStateOf(LocalDateTime.now().plusHours(1).withSecond(0).format(formatter)) }
    var duration by remember { mutableStateOf("60") }
    var price by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var customer by remember { mutableStateOf<CustomerEntity?>(null) }
    var service by remember { mutableStateOf<ServiceEntity?>(null) }
    var customerMenu by remember { mutableStateOf(false) }
    var serviceMenu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var editingAppointment by remember { mutableStateOf<AppointmentEntity?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editDateTime by remember { mutableStateOf("") }
    var editDuration by remember { mutableStateOf("60") }
    var editPrice by remember { mutableStateOf("0.00") }
    var editNotes by remember { mutableStateOf("") }
    var editingBusinessNote by remember { mutableStateOf<BusinessNoteEntity?>(null) }
    var deletingBusinessNote by remember { mutableStateOf<BusinessNoteEntity?>(null) }
    var editNoteTitle by remember { mutableStateOf("") }
    var editNoteContent by remember { mutableStateOf("") }
    var editNoteReminderAt by remember { mutableStateOf("") }
    val context = LocalContext.current
    val agendaActionButtonColors = ButtonDefaults.outlinedButtonColors(
        contentColor = Color(0xFF16D9FF),
        containerColor = Color(0xFF102849),
        disabledContentColor = Color(0xFF7893AE),
        disabledContainerColor = Color(0xFF102849).copy(alpha = 0.45f)
    )
    val agendaPrimaryButtonColors = ButtonDefaults.buttonColors(
        containerColor = Color(0xFF087FA8),
        contentColor = Color.White,
        disabledContainerColor = Color(0xFF087FA8).copy(alpha = 0.42f),
        disabledContentColor = Color(0xFFB9C9E8)
    )
    val agendaFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedLabelColor = Color(0xFF08DFFF),
        unfocusedLabelColor = Color(0xFF9FB4D2),
        focusedBorderColor = Color(0xFF08DFFF),
        unfocusedBorderColor = Color(0xFF39758A).copy(alpha = 0.78f),
        cursorColor = Color(0xFF08DFFF),
        focusedContainerColor = Color(0xFF123B50),
        unfocusedContainerColor = Color(0xFF0B2940)
    )
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notice = if (granted) {
            "Recordatorio guardado. Las notificaciones están habilitadas."
        } else {
            "Recordatorio guardado, pero Android bloqueó las notificaciones. Puedes habilitarlas en Ajustes de la aplicación."
        }
    }
    val showServicePicker = servicesEnabled && agendaMode != "GENERAL"

    LaunchedEffect(refreshKey, showServicePicker) {
        try {
            val result = withContext(Dispatchers.IO) {
                Triple(
                    dao.allAppointments(),
                    dao.allCustomers(),
                    dao.allServices() to dao.allBusinessNotes()
                )
            }
            appointments = result.first
            customers = result.second
            services = if (showServicePicker) result.third.first.filter { it.active } else result.third.first
            businessNotes = result.third.second
            scheduleAgendaReminders(context, businessNotes)
        } catch (e: Exception) { error = e.message ?: "No se pudo cargar la agenda." }
    }

    Column(
        modifier = Modifier.fillMaxWidth()
            .wrapContentWidth(androidx.compose.ui.Alignment.CenterHorizontally)
            .widthIn(max = 980.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF101B3A)),
            border = BorderStroke(1.dp, Color(0xFF16D9FF).copy(alpha = 0.58f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.linearGradient(listOf(Color(0xFF123D62), Color(0xFF171A43), Color(0xFF24183F))))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    when (agendaMode) {
                        "GENERAL" -> "Agenda independiente"
                        "SERVICES" -> "Agenda de servicios"
                        else -> "Agenda del negocio"
                    },
                    color = Color.White, fontSize = 23.sp, lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold, maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    when (agendaMode) {
                        "GENERAL" -> "Organiza reuniones, compromisos, citas y recordatorios sin depender del catálogo de servicios."
                        "SERVICES" -> "Programa citas vinculadas a los servicios de tu negocio. La cita no genera un cobro."
                        else -> "Combina citas de servicios con reuniones, compromisos y recordatorios generales."
                    },
                    color = Color(0xFFD0DDF4), fontSize = 13.sp, lineHeight = 19.sp
                )
            }
        }
        if (agendaMode == "SERVICES" && !servicesEnabled) {
            Text("Para utilizar la modalidad de servicios, activa primero el módulo Servicios desde el Centro de Control o cambia Agenda a modalidad independiente.", color = Color(0xFFFFC15A), fontSize = 13.sp)
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF102849)),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, Color(0xFF16D9FF).copy(alpha = 0.58f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 7.dp)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.linearGradient(listOf(Color(0xFF124361), Color(0xFF102849), Color(0xFF201A45))))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Text("Nueva cita", color = Color(0xFF16D9FF), fontWeight = FontWeight.Bold)
                OutlinedTextField(title, { title = it }, label = { Text("Motivo o título") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                Box {
                    OutlinedButton(onClick = { customerMenu = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp), border = BorderStroke(1.dp, Color(0xFF16D9FF).copy(alpha = 0.72f)), colors = agendaActionButtonColors) { Text(customer?.name ?: "Seleccionar cliente (opcional)", maxLines = 2, softWrap = true, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                    DropdownMenu(customerMenu, { customerMenu = false }) {
                        DropdownMenuItem(text = { Text("Sin cliente") }, onClick = { customer = null; customerMenu = false })
                        customers.filter { it.active }.forEach { c -> DropdownMenuItem(text = { Text(c.name, maxLines = 2, softWrap = true, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }, onClick = { customer = c; customerMenu = false }) }
                    }
                }
                if (showServicePicker) {
                    Box {
                        OutlinedButton(onClick = { serviceMenu = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp), border = BorderStroke(1.dp, Color(0xFF16D9FF).copy(alpha = 0.72f)), colors = agendaActionButtonColors) { Text(service?.name ?: "Seleccionar servicio (opcional)", maxLines = 2, softWrap = true, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        DropdownMenu(serviceMenu, { serviceMenu = false }) {
                            DropdownMenuItem(text = { Text("Sin servicio") }, onClick = { service = null; serviceMenu = false })
                            services.forEach { s -> DropdownMenuItem(text = { Text(s.name, maxLines = 2, softWrap = true, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }, onClick = {
                                service = s
                                if (title.isBlank()) title = s.name
                                if (price.isBlank()) price = BigDecimal.valueOf(s.priceCents, 2).toPlainString()
                                duration = s.durationMinutes.toString()
                                serviceMenu = false
                            }) }
                        }
                    }
    
                }
                OutlinedTextField(dateTime, { dateTime = it.take(16) }, label = { Text("Fecha y hora") }, placeholder = { Text("AAAA-MM-DD HH:MM") }, supportingText = { Text("Formato de 24 horas; ejemplo: 2026-12-19 14:30.") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                OutlinedTextField(notes, { notes = it.take(2000) }, label = { Text("Notas e indicaciones") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4, colors = agendaFieldColors)
                if (LocalConfiguration.current.screenWidthDp < 380) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(duration, { duration = it.filter(Char::isDigit).take(4) }, label = { Text("Duración en minutos") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                        OutlinedTextField(price, { price = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12) }, label = { Text("Precio") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(duration, { duration = it.filter(Char::isDigit).take(4) }, label = { Text("Minutos") }, modifier = Modifier.weight(1f), singleLine = true, colors = agendaFieldColors)
                        OutlinedTextField(price, { price = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12) }, label = { Text("Precio") }, modifier = Modifier.weight(1f), singleLine = true, colors = agendaFieldColors)
                    }
                }
                Button(onClick = {
                    try {
                        val name = title.trim().ifBlank { service?.name.orEmpty() }
                        require(name.isNotBlank()) { "Escribe el motivo o elige un servicio." }
                        if (agendaMode == "SERVICES") require(servicesEnabled && service != null) { "Selecciona un servicio y asegúrate de tener activo el módulo Servicios." }
                        val scheduled = LocalDateTime.parse(dateTime.trim(), formatter)
                        val minutes = duration.toIntOrNull() ?: 0
                        require(minutes in 1..1440) { "La duración debe ser de 1 a 1440 minutos." }
                        val cents = if (price.isBlank() && service != null) service!!.priceCents else
                            BigDecimal(price.ifBlank { "0" }).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
                        require(cents >= 0) { "El precio no puede ser negativo." }
                        val now = LocalDateTime.now().toString()
                        val entry = AppointmentEntity(UUID.randomUUID().toString(), customer?.id, service?.id, name, scheduled.toString(), minutes, cents, "pending", notes.trim(), now, now)
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { dao.insertAppointment(entry) }
                                title = ""; price = ""; notes = ""; customer = null; service = null
                                notice = "Cita guardada. No se ha registrado ingreso ni cobro."
                                error = null
                                onChanged()
                            } catch (e: Exception) { error = e.message ?: "No se pudo guardar la cita." }
                        }
                    } catch (e: Exception) { error = e.message ?: "Revisa los datos." }
                }, modifier = Modifier.fillMaxWidth(), colors = agendaPrimaryButtonColors) { Text("Guardar cita", fontWeight = FontWeight.SemiBold) }
                notice?.let { Text(it, color = Color(0xFF25E69A), fontSize = 12.sp) }
                error?.let { Text(it, color = Color(0xFFFF526D), fontSize = 12.sp) }
            }
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Color(0xFF557FB5).copy(alpha = 0.42f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
        ) {
            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF15385A), Color(0xFF111D3C), Color(0xFF201A43)))).padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Nueva anotación o compromiso", color = Color(0xFF16D9FF), fontWeight = FontWeight.Bold)
                OutlinedTextField(noteTitle, { noteTitle = it.take(120) }, label = { Text("Título") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                OutlinedTextField(noteContent, { noteContent = it.take(3000) }, label = { Text("Detalle / seguimiento") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4, colors = agendaFieldColors)
                OutlinedTextField(noteReminderAt, { noteReminderAt = it.take(16) }, label = { Text("Recordatorio (opcional)") }, placeholder = { Text("AAAA-MM-DD HH:MM") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                Button(onClick = {
                    try {
                        require(noteTitle.isNotBlank()) { "Escribe el título de la anotación." }
                        require(noteContent.isNotBlank()) { "Escribe el detalle o seguimiento." }
                        val reminder = noteReminderAt.trim().takeIf { it.isNotBlank() }?.let { LocalDateTime.parse(it, formatter).toString() }
                        require(reminder == null || LocalDateTime.parse(reminder).isAfter(LocalDateTime.now())) { "La fecha del recordatorio debe ser futura." }
                        val now = LocalDateTime.now().toString()
                        val note = BusinessNoteEntity(UUID.randomUUID().toString(), null, null, noteTitle.trim(), noteContent.trim(), reminder, now, now)
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { dao.insertBusinessNote(note) }
                                scheduleAgendaReminder(context, note)
                                noteTitle = ""; noteContent = ""; noteReminderAt = ""
                                notice = if (reminder != null) {
                                    "Anotación guardada y recordatorio programado."
                                } else {
                                    "Anotación guardada. No se ha generado ninguna venta ni movimiento de caja."
                                }
                                if (reminder != null && Build.VERSION.SDK_INT >= 33 &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                error = null
                                onChanged()
                            } catch (e: Exception) { error = e.message ?: "No se pudo guardar la anotación." }
                        }
                    } catch (e: Exception) { error = e.message ?: "Revisa los datos de la anotación." }
                }, modifier = Modifier.fillMaxWidth(), colors = agendaPrimaryButtonColors) { Text("Guardar anotación", fontWeight = FontWeight.SemiBold) }
            }
        }
        AgendaSectionHeader(
            title = "Compromisos y recordatorios",
            subtitle = "Notas, seguimientos y avisos del negocio",
            count = businessNotes.size,
            accent = Color(0xFF16D9FF)
        )
        businessNotes.forEach { note ->
            Card(
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Color(0xFF557FB5).copy(alpha = 0.42f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
        ) {
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF15385A), Color(0xFF111D3C), Color(0xFF201A43)))).padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(note.title, color = Color.White, fontWeight = FontWeight.Bold)
                    Text(note.content, color = Color(0xFFAFC7E8), fontSize = 13.sp)
                    note.reminderAt?.let { Text("Recordatorio: " + it.replace('T', ' '), color = Color(0xFF16D9FF), fontSize = 12.sp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                editingBusinessNote = note
                                editNoteTitle = note.title
                                editNoteContent = note.content
                                editNoteReminderAt = note.reminderAt?.let { LocalDateTime.parse(it).format(formatter) }.orEmpty()
                                error = null
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFF16D9FF).copy(alpha = 0.65f)),
                            colors = agendaActionButtonColors
                        ) { Text("Editar") }
                        OutlinedButton(
                            onClick = { deletingBusinessNote = note },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFFF718D).copy(alpha = 0.72f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF9AAD), containerColor = Color(0xFF102849))
                        ) { Text("Eliminar") }
                    }
                }
            }
        }
        AgendaSectionHeader(
            title = "Citas y reuniones",
            subtitle = "Seguimiento de compromisos programados",
            count = appointments.size,
            accent = Color(0xFFB68CFF)
        )
        appointments.forEach { a ->
            var editedNotes by remember(a.id, a.notes) { mutableStateOf(a.notes) }
            val customerName = customers.firstOrNull { it.id == a.customerId }?.name ?: "Sin cliente"
            Card(
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Color(0xFF557FB5).copy(alpha = 0.42f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
        ) {
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF15385A), Color(0xFF111D3C), Color(0xFF201A43)))).padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(a.title, color = Color.White, fontWeight = FontWeight.Bold)
                    val serviceName = services.firstOrNull { it.id == a.serviceId }?.name
                    Text(listOfNotNull(customerName, serviceName, a.scheduledAt.replace('T', ' ') + " · " + a.durationMinutes + " min").joinToString(" · "), color = Color(0xFFAFC7E8), fontSize = 12.sp)
                    Text("Precio acordado: " + BigDecimal.valueOf(a.agreedPriceCents, 2).toPlainString() + " · " + appointmentStatusLabel(a.status), color = Color(0xFF16D9FF), fontSize = 12.sp)
                    OutlinedTextField(editedNotes, { editedNotes = it.take(2000) }, label = { Text("Notas / recordatorio") }, modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 3, enabled = a.status == "pending" || a.status == "confirmed", colors = agendaFieldColors)
                    OutlinedButton(onClick = {
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { dao.updateAppointmentNotes(a.id, editedNotes.trim(), LocalDateTime.now().toString()) }
                                notice = "Notas de la cita actualizadas."
                                error = null
                                onChanged()
                            } catch (e: Exception) { error = e.message ?: "No se pudieron guardar las notas." }
                        }
                    }, modifier = Modifier.fillMaxWidth(), enabled = a.status == "pending" || a.status == "confirmed", shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Color(0xFF16D9FF).copy(alpha = 0.65f)), colors = agendaActionButtonColors) { Text("Guardar notas") }
                    if (a.status == "pending" || a.status == "confirmed") {
                        OutlinedButton(
                            onClick = {
                                editingAppointment = a
                                editTitle = a.title
                                editDateTime = LocalDateTime.parse(a.scheduledAt).format(formatter)
                                editDuration = a.durationMinutes.toString()
                                editPrice = BigDecimal.valueOf(a.agreedPriceCents, 2).toPlainString()
                                editNotes = a.notes
                                error = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFF16D9FF).copy(alpha = 0.65f)),
                            colors = agendaActionButtonColors
                        ) { Text("Editar cita") }
                    }
                    if (a.status != "completed" && a.status != "cancelled") {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { scope.launch { try { withContext(Dispatchers.IO) { dao.updateAppointmentStatus(a.id, "confirmed", LocalDateTime.now().toString()) }; notice = "Cita confirmada."; error = null; onChanged() } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (e: Exception) { error = e.message ?: "No se pudo confirmar la cita." } } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(11.dp), border = BorderStroke(1.dp, Color(0xFF16D9FF).copy(alpha = 0.65f)), colors = agendaActionButtonColors) { Text("Confirmar") }
                            OutlinedButton(onClick = { scope.launch { try { withContext(Dispatchers.IO) { dao.updateAppointmentStatus(a.id, "completed", LocalDateTime.now().toString()) }; notice = "Cita marcada como realizada. Para cobrar, agrega el servicio desde Ventas."; error = null; onChanged() } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (e: Exception) { error = e.message ?: "No se pudo completar la cita." } } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(11.dp), border = BorderStroke(1.dp, Color(0xFF25E69A).copy(alpha = 0.65f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF8BE6C2), containerColor = Color(0xFF102849))) { Text("Realizado") }
                            OutlinedButton(onClick = { scope.launch { try { withContext(Dispatchers.IO) { dao.updateAppointmentStatus(a.id, "cancelled", LocalDateTime.now().toString()) }; notice = "Cita cancelada."; error = null; onChanged() } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (e: Exception) { error = e.message ?: "No se pudo cancelar la cita." } } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(11.dp), border = BorderStroke(1.dp, Color(0xFFFF718D).copy(alpha = 0.72f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF9AAD), containerColor = Color(0xFF102849))) { Text("Cancelar", maxLines = 2, softWrap = true, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        }
                    }
                }
            }
        }
    }
    if (editingBusinessNote != null) {
        AlertDialog(
            onDismissRequest = { editingBusinessNote = null },
            containerColor = Color(0xFF0D1B36),
            title = { Text("Editar compromiso", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Actualiza el título, detalle o recordatorio. Deja la fecha vacía para quitar el aviso programado.", color = Color(0xFFAFC7E8), fontSize = 12.sp)
                    OutlinedTextField(editNoteTitle, { editNoteTitle = it.take(120) }, label = { Text("Título") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                    OutlinedTextField(editNoteContent, { editNoteContent = it.take(3000) }, label = { Text("Detalle / seguimiento") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4, colors = agendaFieldColors)
                    OutlinedTextField(editNoteReminderAt, { editNoteReminderAt = it.take(16) }, label = { Text("Recordatorio (opcional)") }, placeholder = { Text("AAAA-MM-DD HH:MM") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = editingBusinessNote ?: return@TextButton
                    try {
                        val normalizedReminder = editNoteReminderAt.trim().takeIf { it.isNotBlank() }
                            ?.let { LocalDateTime.parse(it, formatter).toString() }
                        require(normalizedReminder == null || LocalDateTime.parse(normalizedReminder).isAfter(LocalDateTime.now())) {
                            "La fecha del recordatorio debe ser futura."
                        }
                        scope.launch {
                            try {
                                val updatedAt = LocalDateTime.now().toString()
                                withContext(Dispatchers.IO) {
                                    dao.updateBusinessNote(target.id, editNoteTitle.trim(), editNoteContent.trim(), normalizedReminder, updatedAt)
                                }
                                scheduleAgendaReminder(context, target.copy(
                                    title = editNoteTitle.trim(),
                                    content = editNoteContent.trim(),
                                    reminderAt = normalizedReminder,
                                    updatedAt = updatedAt
                                ))
                                if (normalizedReminder != null && Build.VERSION.SDK_INT >= 33 &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                editingBusinessNote = null
                                notice = "Compromiso actualizado. El recordatorio anterior fue reemplazado o cancelado."
                                error = null
                                onChanged()
                            } catch (e: Exception) {
                                error = e.message ?: "No se pudo actualizar el compromiso."
                            }
                        }
                    } catch (e: Exception) {
                        error = e.message ?: "Revisa los datos del compromiso."
                    }
                }) { Text("Guardar cambios", color = Color(0xFF16D9FF)) }
            },
            dismissButton = {
                TextButton(onClick = { editingBusinessNote = null }) { Text("Cancelar", color = Color(0xFFAFC7E8)) }
            }
        )
    }
    if (deletingBusinessNote != null) {
        AlertDialog(
            onDismissRequest = { deletingBusinessNote = null },
            containerColor = Color(0xFF0D1B36),
            title = { Text("Eliminar compromiso", color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text("Se eliminará esta anotación y se cancelará su recordatorio pendiente.", color = Color(0xFFAFC7E8)) },
            confirmButton = {
                TextButton(onClick = {
                    val target = deletingBusinessNote ?: return@TextButton
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { dao.deleteBusinessNote(target.id) }
                            androidx.work.WorkManager.getInstance(context).cancelUniqueWork("agenda-note-${target.id}")
                            deletingBusinessNote = null
                            notice = "Compromiso eliminado y recordatorio cancelado."
                            error = null
                            onChanged()
                        } catch (e: Exception) {
                            error = e.message ?: "No se pudo eliminar el compromiso."
                        }
                    }
                }) { Text("Eliminar", color = Color(0xFFFF526D)) }
            },
            dismissButton = {
                TextButton(onClick = { deletingBusinessNote = null }) { Text("Conservar", color = Color(0xFFAFC7E8)) }
            }
        )
    }
    if (editingAppointment != null) {
        AlertDialog(
            onDismissRequest = { editingAppointment = null },
            containerColor = Color(0xFF0D1B36),
            title = { Text("Editar cita", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Puedes corregir la información mientras la cita esté pendiente o confirmada. Las citas realizadas o canceladas conservan su historial.", color = Color(0xFFAFC7E8), fontSize = 12.sp)
                    OutlinedTextField(editTitle, { editTitle = it.take(160) }, label = { Text("Motivo o título") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                    OutlinedTextField(editDateTime, { editDateTime = it.take(16) }, label = { Text("Fecha y hora") }, placeholder = { Text("AAAA-MM-DD HH:MM") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                    if (LocalConfiguration.current.screenWidthDp < 380) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(editDuration, { editDuration = it.filter(Char::isDigit).take(4) }, label = { Text("Duración en minutos") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                            OutlinedTextField(editPrice, { editPrice = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12) }, label = { Text("Precio") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = agendaFieldColors)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(editDuration, { editDuration = it.filter(Char::isDigit).take(4) }, label = { Text("Minutos") }, modifier = Modifier.weight(1f), singleLine = true, colors = agendaFieldColors)
                            OutlinedTextField(editPrice, { editPrice = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12) }, label = { Text("Precio") }, modifier = Modifier.weight(1f), singleLine = true, colors = agendaFieldColors)
                        }
                    }
                    OutlinedTextField(editNotes, { editNotes = it.take(2000) }, label = { Text("Notas e indicaciones") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4, colors = agendaFieldColors)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = editingAppointment ?: return@TextButton
                    try {
                        val normalizedTitle = editTitle.trim()
                        require(normalizedTitle.isNotBlank()) { "El motivo o título es obligatorio." }
                        val scheduled = LocalDateTime.parse(editDateTime.trim(), formatter).toString()
                        val minutes = editDuration.toIntOrNull() ?: 0
                        require(minutes in 1..1440) { "La duración debe estar entre 1 y 1440 minutos." }
                        val cents = BigDecimal(editPrice.ifBlank { "0" }).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
                        require(cents >= 0L) { "El precio no puede ser negativo." }
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    dao.updateAppointmentDetails(target.id, normalizedTitle, scheduled, minutes, cents, editNotes.trim(), LocalDateTime.now().toString())
                                }
                                editingAppointment = null
                                notice = "Cita actualizada correctamente."
                                error = null
                                onChanged()
                            } catch (e: Exception) {
                                error = e.message ?: "No se pudo actualizar la cita."
                            }
                        }
                    } catch (e: Exception) {
                        error = e.message ?: "Revisa los datos de la cita."
                    }
                }) { Text("Guardar cambios", color = Color(0xFF16D9FF)) }
            },
            dismissButton = {
                TextButton(onClick = { editingAppointment = null }) { Text("Cancelar", color = Color(0xFFAFC7E8)) }
            }
        )
    }

}


private fun appointmentStatusLabel(status: String): String = when (status) {
    "pending" -> "Pendiente"
    "confirmed" -> "Confirmada"
    "completed" -> "Realizada"
    "cancelled" -> "Cancelada"
    else -> "Estado desconocido"
}


@Composable
private fun AgendaSectionHeader(
    title: String,
    subtitle: String,
    count: Int,
    accent: Color
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF101B3A)),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(accent.copy(alpha = 0.17f), Color(0xFF101B3A), Color(0xFF171A43))
                    )
                )
                .padding(horizontal = 15.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Color(0xFFAFC7E8), fontSize = 12.sp)
            }
            Box(
                modifier = Modifier
                    .background(accent.copy(alpha = 0.16f), RoundedCornerShape(11.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(count.toString(), color = accent, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}
