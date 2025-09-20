// app/src/main/java/com/duomessenger/MainActivity.kt
//package com.duomessenger
package com.duocrypt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.duomessenger.data.ChatRepository
import com.duomessenger.logic.Pairing
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = FirebaseFirestore.getInstance()
        val auth = FirebaseAuth.getInstance()
        setContent {
            MaterialTheme {
                AppRoot(db, auth, this)
            }
        }
    }
}

@Composable
fun AppRoot(db: FirebaseFirestore, auth: FirebaseAuth, activity: ComponentActivity) {
    var signedIn by remember { mutableStateOf(auth.currentUser != null) }

    LaunchedEffect(Unit) {
        if (!signedIn) {
            // Anonymous sign‑in for MVP; switch to email/phone for real use
            auth.signInAnonymously()
                .addOnSuccessListener { signedIn = true }
        }
    }

    if (!signedIn) {
        Box(Modifier.fillMaxSize()) {
            CircularProgressIndicator()
        }
    } else {
        DuoHome(db, auth, activity)
    }
}

@Composable
fun DuoHome(db: FirebaseFirestore, auth: FirebaseAuth, activity: ComponentActivity) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val repo = remember { ChatRepository(db, auth, ctx) }
    val pairing = remember { Pairing(db, auth) }

    var roomId by remember { mutableStateOf<String?>(null) }
    var messages by remember { mutableStateOf<List<Pair<Boolean, String>>>(emptyList()) }
    var inviteCode by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        repo.ensureKeyUploaded()
        runCatching { roomId = repo.getRoomId() }
    }

    if (roomId == null) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Pair your chat (just the two of you)", style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    activity.lifecycleScope.launch {
                        inviteCode = pairing.createInvite()
                    }
                }) { Text("Create Invite Code") }
                if (inviteCode.isNotBlank()) Text("Code: $inviteCode", style = MaterialTheme.typography.bodyLarge)
            }
            HorizontalDivider()
            var code by remember { mutableStateOf("") }
            OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Enter Code") })
            Button(onClick = {
                activity.lifecycleScope.launch {
                    runCatching { pairing.joinWithCode(code.trim()) }.onSuccess {
                        roomId = repo.getRoomId()
                    }
                }
            }) { Text("Join") }
        }
    } else {
        // Chat screen
        LaunchedEffect(roomId) {
            repo.observeMessages(roomId!!).collect { res ->
                res.onSuccess { messages = it }
            }
        }
        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f).padding(12.dp), reverseLayout = false) {
                items(messages) { (mine, text) ->
                    val align = if (mine) Arrangement.End else Arrangement.Start
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = align) {
                        Card(Modifier.padding(6.dp)) { Text(text, Modifier.padding(12.dp)) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    Modifier.weight(1f),
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("Type a message…") }
                )
                Button(onClick = {
                    val r = roomId!!
                    activity.lifecycleScope.launch {
                        if (input.isNotBlank()) {
                            repo.sendMessage(r, input)
                            input = ""
                        }
                    }
                }) { Text("Send") }
            }
        }
    }
}