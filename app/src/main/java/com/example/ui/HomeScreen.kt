package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.Contact

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: ContactViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // State observation
    val contacts by viewModel.contactsList.collectAsStateWithLifecycle()
    val isProcessing by viewModel.isProcessing.collectAsStateWithLifecycle()
    val commandInput by viewModel.commandInput.collectAsStateWithLifecycle()
    val lastResult by viewModel.lastResult.collectAsStateWithLifecycle()
    val isAiPowered by viewModel.isAiPowered.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchUiQuery.collectAsStateWithLifecycle()

    // Key evaluation (is Gemini ready?)
    val hasApiKey = remember {
        val key = BuildConfig.GEMINI_API_KEY
        key.isNotEmpty() && key != "MY_GEMINI_API_KEY"
    }

    // Call permission states
    var hasCallPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CALL_PHONE
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    // Launcher for CALL_PHONE permission
    val dialPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCallPermission = granted
        if (granted) {
            Toast.makeText(context, "Direct dial permission granted!", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Using system dial panel as graceful fallback.", Toast.LENGTH_LONG).show()
        }
    }

    // Event Collector Flow
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.CallNumber -> {
                    if (hasCallPermission) {
                        try {
                            val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:${event.number}")).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            context.startActivity(intent)
                        } catch (e: SecurityException) {
                            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${event.number}")).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            context.startActivity(intent)
                        }
                    } else {
                        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${event.number}")).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                    }
                }
                is UiEvent.ShowToast -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Manual add form toggle state
    var showManualAddForm by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color(0xFFFBFCFF) // Pristine light bento background
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Bento Header Custom Row (AutoContact + Initials Avatar)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "AutoContact",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            fontSize = 26.sp
                        ),
                        color = Color(0xFF191C1E)
                    )
                    Text(
                        text = "Bento Command speed dialer",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF74777F)
                    )
                }

                // Custom Personalized Initials Token for user
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFD1E4FF)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "IB",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF001D36)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                // TILE 1: Listening / Command Action Core Bento Block (Full Width)
                item {
                    BentoActiveStatusCard(
                        commandInput = commandInput,
                        isProcessing = isProcessing,
                        lastResult = lastResult,
                        isAiPowered = isAiPowered,
                        onInputChanged = viewModel::updateCommandInput,
                        onSubmitCommand = {
                            keyboardController?.hide()
                            viewModel.processCommand(commandInput)
                        },
                        onClearLogs = viewModel::clearCommandLogs
                    )
                }

                // TILES ROW 2: Multi-column Split Bento Row
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Left Tile: Toggle Add Contact Form
                        Card(
                            onClick = { showManualAddForm = !showManualAddForm },
                            modifier = Modifier
                                .weight(1f)
                                .height(140.dp)
                                .testTag("bento_add_new_button"),
                            shape = RoundedCornerShape(28.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (showManualAddForm) Color(0xFFD2D3DD) else Color(0xFFE1E2EC)
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .background(Color(0xFF001D36), RoundedCornerShape(16.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (showManualAddForm) Icons.Default.Close else Icons.Default.Add,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Text(
                                    text = if (showManualAddForm) "Close Form" else "Add New\nContact",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = 18.sp
                                    ),
                                    color = Color(0xFF191C1E),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        // Right Tile: Call Helper Launch Option
                        Card(
                            onClick = {
                                if (!hasCallPermission) {
                                    dialPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
                                } else {
                                    Toast.makeText(context, "Call Permission has already been granted!", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(140.dp)
                                .testTag("bento_permission_button"),
                            shape = RoundedCornerShape(28.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = Color(0xFF0061A4)
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .background(Color.White.copy(alpha = 0.2f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Phone,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Text(
                                    text = "☏ KEYPAD",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                // TILE 3: Manual Add expansion layout transition
                item {
                    AnimatedVisibility(
                        visible = showManualAddForm,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        BentoManualFormCard(
                            onSave = { name, phone ->
                                viewModel.addContactDirect(name, phone)
                                showManualAddForm = false
                            }
                        )
                    }
                }

                // TILE 4: System Status indicator Card
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFF4F3F7), RoundedCornerShape(24.dp))
                            .border(BorderStroke(1.dp, Color(0xFFE1E2EC)), RoundedCornerShape(24.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val dotColor = if (hasCallPermission) Color(0xFF4CAF50) else Color(0xFFFF9800)
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(dotColor, CircleShape)
                            )
                            Text(
                                text = if (hasCallPermission) "System resides ready for caller commands" else "System is using dialer preset fallback",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF44474E)
                            )
                        }
                        Text(
                            text = "V 2.0.4",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF74777F)
                        )
                    }
                }

                // TILE 5: Directory section wrapper bento panel
                item {
                    BentoContactsPanelHeader(
                        query = searchQuery,
                        onQueryChanged = { viewModel.searchUiQuery.value = it }
                    )
                }

                if (contacts.isEmpty()) {
                    item {
                        EmptyContactsState(
                            query = searchQuery,
                            onResetQuery = { viewModel.searchUiQuery.value = "" }
                        )
                    }
                } else {
                    items(contacts, key = { it.id }) { contact ->
                        BentoContactItemRow(
                            contact = contact,
                            onCallClick = { viewModel.makeCallDirect(contact.phoneNumber) },
                            onDeleteClick = { viewModel.deleteContactDirect(contact) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BentoActiveStatusCard(
    commandInput: String,
    isProcessing: Boolean,
    lastResult: com.example.api.CommandResult?,
    isAiPowered: Boolean,
    onInputChanged: (String) -> Unit,
    onSubmitCommand: () -> Unit,
    onClearLogs: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bento_status_card"),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFFD1E4FF)
        )
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Pill + Actions top line
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color(0xFF001D36),
                    shape = RoundedCornerShape(50.dp)
                ) {
                    Text(
                        text = if (isProcessing) "ANALYZING..." else "ACTIVE NOW",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        ),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }

                if (lastResult != null) {
                    IconButton(
                        onClick = onClearLogs,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reset status screen logs",
                            tint = Color(0xFF001D36)
                        )
                    }
                }
            }

            // Status message info
            Column {
                Text(
                    text = "Auto-Dialer Service",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF001D36).copy(alpha = 0.8f)
                )
                Text(
                    text = if (isProcessing) "Parsing speech..." else "Listening...",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 28.sp
                    ),
                    color = Color(0xFF001D36)
                )
            }

            // Command field styled cleanly inside Bento card as part of its aesthetic
            OutlinedTextField(
                value = commandInput,
                onValueChange = onInputChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("command_input_box"),
                placeholder = {
                    Text(
                        text = "e.g. 'Add Sarah 07123...' or 'Call Sarah'",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF001D36).copy(alpha = 0.4f)
                    )
                },
                trailingIcon = {
                    if (isProcessing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF001D36)
                        )
                    } else {
                        IconButton(
                            onClick = onSubmitCommand,
                            enabled = commandInput.isNotBlank(),
                            modifier = Modifier.testTag("send_command_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Send,
                                contentDescription = "Submit dial instruction",
                                tint = if (commandInput.isNotBlank()) Color(0xFF001D36) else Color(0xFF001D36).copy(alpha = 0.2f)
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSubmitCommand() }),
                shape = RoundedCornerShape(14.dp),
                maxLines = 2,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF001D36),
                    unfocusedBorderColor = Color(0xFF001D36).copy(alpha = 0.3f),
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White.copy(alpha = 0.7f),
                    focusedTextColor = Color(0xFF001D36),
                    unfocusedTextColor = Color(0xFF001D36)
                )
            )

            // Dynamic instruction feedback bubble
            if (lastResult != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val actionBg = when (lastResult.action) {
                                    "ADD" -> Color(0xFF4CAF50)
                                    "CALL" -> Color(0xFF2196F3)
                                    "DELETE" -> Color(0xFFE91E63)
                                    else -> Color(0xFF74777F)
                                }
                                Box(
                                    modifier = Modifier
                                        .background(actionBg, RoundedCornerShape(4.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = lastResult.action,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (lastResult.contactName != null) {
                                    Text(
                                        text = lastResult.contactName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF001D36)
                                    )
                                }
                            }

                            Text(
                                text = if (isAiPowered) "AI parsed" else "Regex fallback",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF74777F)
                            )
                        }

                        Text(
                            text = lastResult.feedbackMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF191C1E)
                        )
                    }
                }
            } else {
                // Symmetrical footer fallback tip inside bento
                Text(
                    text = "\"Add David with number 071234...\"",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = Color(0xFF001D36).copy(alpha = 0.7f),
                    modifier = Modifier
                        .background(Color.White.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun BentoManualFormCard(
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("manual_add_card"),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        border = BorderStroke(1.dp, Color(0xFFC4C6D0))
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Manual Entry Card",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF191C1E)
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Contact Name") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manual_name_field"),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF0061A4),
                    unfocusedBorderColor = Color(0xFFC4C6D0)
                )
            )

            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Phone Number") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manual_phone_field"),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF0061A4),
                    unfocusedBorderColor = Color(0xFFC4C6D0)
                )
            )

            Button(
                onClick = {
                    if (name.isNotBlank() && phone.isNotBlank()) {
                        onSave(name, phone)
                        name = ""
                        phone = ""
                    }
                },
                modifier = Modifier
                    .align(Alignment.End)
                    .testTag("manual_save_button"),
                enabled = name.isNotBlank() && phone.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF0061A4),
                    contentColor = Color.White
                )
            ) {
                Text("Register")
            }
        }
    }
}

@Composable
fun BentoContactsPanelHeader(
    query: String,
    onQueryChanged: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "REGISTERED",
                style = MaterialTheme.typography.labelMedium.copy(
                    letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = Color(0xFF44474E)
            )
        }

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChanged,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("contact_search_bar"),
            placeholder = { Text("Filter contacts list...") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = Color(0xFF44474E)
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChanged("") }) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Reset filter"
                        )
                    }
                }
            },
            shape = RoundedCornerShape(16.dp),
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                focusedBorderColor = Color(0xFF0061A4),
                unfocusedBorderColor = Color(0xFFC4C6D0)
            )
        )
    }
}

@Composable
fun BentoContactItemRow(
    contact: Contact,
    onCallClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("contact_item_row_${contact.name.lowercase().replace(" ", "_")}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        border = BorderStroke(1.dp, Color(0xFFE1E2EC))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val firstLetter = remember(contact.name) {
                if (contact.name.isNotEmpty()) contact.name[0].toString().uppercase() else "C"
            }
            // Styled clean Bento letter tokens
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE1E2EC)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = firstLetter,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFF001D36),
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 2.dp)
            ) {
                Text(
                    text = contact.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF191C1E),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = contact.phoneNumber,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFF44474E),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // High priority call trigger inside Row
            IconButton(
                onClick = onCallClick,
                modifier = Modifier
                    .size(40.dp)
                    .background(Color(0xFFD1E4FF), CircleShape)
                    .testTag("row_call_button_${contact.name.lowercase().replace(" ", "_")}")
            ) {
                Icon(
                    imageVector = Icons.Default.Phone,
                    contentDescription = "Place automatic call to ${contact.name}",
                    tint = Color(0xFF001D36),
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Delete trigger
            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier
                    .size(40.dp)
                    .background(Color(0xFFFDE2EC), CircleShape)
                    .testTag("row_delete_button_${contact.name.lowercase().replace(" ", "_")}")
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete contact ${contact.name}",
                    tint = Color(0xFFC62828),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun EmptyContactsState(
    query: String,
    onResetQuery: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(Color(0xFFF4F3F7), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (query.isEmpty()) Icons.Default.Person else Icons.Default.Search,
                    contentDescription = null,
                    tint = Color(0xFF44474E).copy(alpha = 0.5f),
                    modifier = Modifier.size(36.dp)
                )
            }

            Text(
                text = if (query.isEmpty()) "Your Contact Speed Wallet is Empty" else "No matching contacts found",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF191C1E),
                textAlign = TextAlign.Center
            )

            Text(
                text = if (query.isEmpty()) {
                    "Try registering someone with the Active Status card. Type or speak 'Add [name] [number]' dynamically."
                } else {
                    "No results found matching '$query'. Check your syntax or reset filter."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF44474E).copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )

            if (query.isNotEmpty()) {
                Button(
                    onClick = onResetQuery,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF0061A4),
                        contentColor = Color.White
                    )
                ) {
                    Text("Clear Filter")
                }
            }
        }
    }
}

