package com.example.bluevault

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*
import androidx.core.content.FileProvider
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp


private const val TAG = "BlueVault"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate()")
        enableEdgeToEdge()

        // Cerrar sesión para asegurarnos de empezar limpio
        FirebaseAuth.getInstance().signOut()

        setContent {
            BlueVaultTheme {
                AuthGate(this)
            }
        }
    }
}

// ---------------- AUTH GATE ----------------

//@Composable
//fun AuthGate(context: Context) {
//    var uid by remember { mutableStateOf<String?>(null) }
//    var error by remember { mutableStateOf<String?>(null) }
//
//    LaunchedEffect(Unit) {
//        Log.d(TAG, "AuthGate started")
//        val auth = FirebaseAuth.getInstance()
//        if (auth.currentUser != null) {
//            uid = auth.currentUser!!.uid
//            Log.d(TAG, "User already logged in: $uid")
//        } else {
//            Log.d(TAG, "No user, signing in anonymously")
//            auth.signInAnonymously()
//                .addOnSuccessListener { uid = it.user!!.uid; Log.d(TAG, "Anonymous login SUCCESS: $uid") }
//                .addOnFailureListener { error = it.message; Log.e(TAG, "Anonymous login FAILED", it) }
//        }
//    }
//
//    when {
//        uid != null -> VaultHome(context, uid!!)
//        error != null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
//            Text("Error de autenticación:\n$error")
//        }
//        else -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
//    }
//}

@Composable
fun AuthGate(context: Context) {
    val auth = FirebaseAuth.getInstance()
    var user by remember { mutableStateOf(auth.currentUser) }

    LaunchedEffect(Unit) {
        user = auth.currentUser
    }

    if (user != null) {
        VaultHome(context, user!!.uid)
    } else {
        LoginScreen(
            onLoginSuccess = {
                user = FirebaseAuth.getInstance().currentUser
            }
        )
    }
}

// ---------------- LOGIN SCREEN ----------------

@Composable
fun LoginScreen(onLoginSuccess: () -> Unit) {
    val auth = FirebaseAuth.getInstance()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                Text(
                    text = "BlueVault",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(24.dp))

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Correo electrónico") },
                    singleLine = true
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Contraseña") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )

                Spacer(Modifier.height(20.dp))

                error?.let {
                    Text(it, color = Color.Red)
                    Spacer(Modifier.height(8.dp))
                }

                Button(
                    onClick = {
                        loading = true
                        error = null

                        auth.signInWithEmailAndPassword(email.trim(), password)
                            .addOnSuccessListener {
                                loading = false
                                onLoginSuccess()
                            }
                            .addOnFailureListener {
                                loading = false
                                error = "Credenciales incorrectas"
                            }
                    },
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Iniciar sesión")
                }
            }
        }
    }
}


// ---------------- VAULT HOME ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultHome(context: Context, uid: String) {
    val documents = remember { mutableStateListOf<VaultDocument>() }
    var attempts by remember { mutableStateOf(0) }
    var previewFile by remember { mutableStateOf<VaultDocument?>(null) }

    // ---------------- Carga inicial ----------------
    LaunchedEffect(uid, attempts) {
        if (attempts == 0) {
            val localDocs = loadLocalFiles(context)
            if (localDocs.isNotEmpty()) {
                documents.addAll(localDocs)
                Log.d(TAG, "Archivos locales cargados: ${localDocs.size}")
            }
        }
        loadDocumentsFromFirestore(uid, documents)
        if (documents.isEmpty() && attempts < 10) {
            delay(10_000)
            attempts += 1
        }
    }

    // ---------------- Picker ----------------
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { handleSelectedFile(context, uid, it, documents) }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("BlueVault") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { launcher.launch(arrayOf("image/*", "application/pdf")) }) { Text("+") }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize().padding(16.dp)) {
            Text("Tus documentos cifrados", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            if (documents.isEmpty()) Text("No hay documentos todavía", color = Color.Gray)
            documents.forEach { doc ->
                DocumentCard(doc) { clickedDoc -> previewFile = clickedDoc }
            }
        }

        previewFile?.let { doc ->
            PreviewFileDialog(
                file = File(doc.rutaLocal),
                originalName = doc.nombre,
                uid = uid,
                docId = doc.id,
                onDismiss = { previewFile = null },
                onDelete = { documents.remove(doc) },
                onCopy = { /* implementar copiar */ },
                onRename = { /* implementar renombrar y actualizar Firestore */ }
            )
        }
    }
}

// ---------------- HANDLE FILE ----------------

fun handleSelectedFile(context: Context, uid: String, uri: Uri, documents: MutableList<VaultDocument>) {
    try {
        val (savedFile, originalName) = saveFileToPrivateStorage(context, uri)
        Log.d(TAG, "Archivo guardado localmente: ${savedFile.absolutePath}, original: $originalName")

        val doc = VaultDocument(
            nombre = originalName,
            tipo = context.contentResolver.getType(uri) ?: "desconocido",
            rutaLocal = savedFile.absolutePath,
            fecha = currentDate()
        )

        saveDocumentMetadataFirestore(uid, doc)
        documents.add(doc)
        Log.d(TAG, "Documento agregado a la UI y Firestore: ${doc.nombre}")
    } catch (e: Exception) {
        Log.e(TAG, "Error manejando archivo seleccionado", e)
    }
}

// ---------------- DOCUMENT CARD ----------------

@Composable
fun DocumentCard(doc: VaultDocument, onClick: (VaultDocument) -> Unit) {
    val gradient = Brush.horizontalGradient(listOf(Color(0xFF0A84FF), Color(0xFF5AC8FA)))
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable { onClick(doc) }) {
        Row(modifier = Modifier.background(gradient).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(doc.nombre, color = Color.White, fontWeight = FontWeight.Bold)
                Text(doc.fecha, color = Color.White.copy(alpha = 0.8f))
                Text(doc.tipo, color = Color.White.copy(alpha = 0.7f))
            }
            Text("Protegido", color = Color.White)
        }
    }
}

// ---------------- PREVIEW DIALOG ----------------

@Composable
fun PreviewFileDialog(
    file: File,
    originalName: String,
    uid: String,
    docId: String,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    onRename: () -> Unit
) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.9f)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Previsualización: $originalName", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(16.dp))

                when {
                    file.extension.lowercase() in listOf("png", "jpg", "jpeg") -> {
                        val bitmap = BitmapFactory.decodeStream(file.inputStream())
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                    file.extension.lowercase() == "pdf" -> {
                        Text(
                            "PDF no se puede previsualizar en Compose.\nAbrir con app externa.",
                            color = Color.Gray
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = {
                            val intent = Intent(Intent.ACTION_VIEW)
                            intent.setDataAndType(
                                FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.provider",
                                    file
                                ),
                                "application/pdf"
                            )
                            intent.flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                            context.startActivity(intent)
                        }) { Text("Abrir PDF") }
                    }
                    else -> Text("Tipo de archivo no soportado", color = Color.Gray)
                }

                Spacer(Modifier.height(16.dp))

                // ---------------- Botones con iconos ----------------
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            file.delete()
                            Log.d(TAG, "Archivo local eliminado: ${file.absolutePath}")
                            deleteDocumentFirestore(uid, docId) { onDelete() }
                            onDismiss()
                        },
                        modifier = Modifier.size(60.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = Color.Red)
                    }

                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.size(60.dp)
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copiar", tint = Color(0xFF0A84FF))
                    }

                    IconButton(
                        onClick = onRename,
                        modifier = Modifier.size(60.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Renombrar", tint = Color(0xFF5AC8FA))
                    }
                }

                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(top = 8.dp)
                ) {
                    Text("Cerrar")
                }
            }
        }
    }
}
// ---------------- BORRAR FIRESTORE ----------------

fun deleteDocumentFirestore(uid: String, docId: String, onComplete: () -> Unit) {
    val db = FirebaseFirestore.getInstance()
    db.collection("users").document(uid).collection("documents").document(docId)
        .delete()
        .addOnSuccessListener { Log.d(TAG, "Documento eliminado de Firestore: $docId"); onComplete() }
        .addOnFailureListener { e -> Log.e(TAG, "Error eliminando documento de Firestore", e) }
}

// ---------------- MODELO ----------------

data class VaultDocument(
    var id: String = "",
    var nombre: String = "",
    var tipo: String = "",
    var rutaLocal: String = "",
    var fecha: String = ""
)

// ---------------- FIRESTORE ----------------

fun saveDocumentMetadataFirestore(uid: String, doc: VaultDocument) {
    try {
        val db = FirebaseFirestore.getInstance()
        val collectionRef = db.collection("users").document(uid).collection("documents")
        collectionRef.add(doc)
            .addOnSuccessListener { ref -> doc.id = ref.id; Log.d(TAG, "Documento guardado en Firestore ID=${ref.id}") }
            .addOnFailureListener { e -> Log.e(TAG, "Error guardando documento en Firestore", e) }
    } catch (e: Exception) {
        Log.e(TAG, "Excepción guardando documento", e)
    }
}

fun loadDocumentsFromFirestore(uid: String, documents: MutableList<VaultDocument>) {
    val db = FirebaseFirestore.getInstance()
    val collectionRef = db.collection("users").document(uid).collection("documents")
    collectionRef.get()
        .addOnSuccessListener { snapshot ->
            documents.clear()
            for (docSnap in snapshot.documents) {
                val doc = docSnap.toObject(VaultDocument::class.java)
                doc?.let { it.id = docSnap.id; documents.add(it) }
            }
            Log.d(TAG, "Documentos cargados desde Firestore: ${documents.size}")
        }
        .addOnFailureListener { e -> Log.e(TAG, "Error cargando documentos de Firestore", e) }
}

// ---------------- STORAGE LOCAL ----------------

fun saveFileToPrivateStorage(context: Context, uri: Uri): Pair<File, String> {
    val mimeType = context.contentResolver.getType(uri)
    val extension = when (mimeType) {
        null -> "dat"
        "image/jpeg" -> "jpeg"
        "image/jpg" -> "jpg"
        "image/png" -> "png"
        "application/pdf" -> "pdf"
        else -> mimeType.substringAfterLast("/")
    }

    val originalName = queryName(context, uri) ?: "archivo_desconocido"
    val dir = File(context.filesDir, "encrypted"); if (!dir.exists()) dir.mkdirs()
    val file = File(dir, "vault_${System.currentTimeMillis()}.$extension")

    val inputStream: InputStream = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("InputStream null")
    val outputStream = FileOutputStream(file); inputStream.copyTo(outputStream); inputStream.close(); outputStream.close()

    return Pair(file, originalName)
}

fun queryName(context: Context, uri: Uri): String? {
    val cursor = context.contentResolver.query(uri, null, null, null, null)
    cursor?.use {
        if (it.moveToFirst()) {
            val nameIndex = it.getColumnIndex("_display_name")
            if (nameIndex != -1) return it.getString(nameIndex)
        }
    }
    return null
}

fun loadLocalFiles(context: Context): List<VaultDocument> {
    val dir = File(context.filesDir, "encrypted")
    if (!dir.exists()) return emptyList()
    return dir.listFiles()?.map {
        VaultDocument(
            nombre = it.nameWithoutExtension,
            tipo = "Archivo",
            rutaLocal = it.absolutePath,
            fecha = currentDate()
        )
    } ?: emptyList()
}

fun currentDate(): String = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())

// ---------------- TEMA ----------------

@Composable
fun BlueVaultTheme(content: @Composable () -> Unit) {
    val colorScheme = darkColorScheme(
        primary = Color(0xFF0A84FF),
        secondary = Color(0xFF5AC8FA),
        background = Color(0xFF0B1220),
        surface = Color(0xFF111A2C)
    )
    MaterialTheme(colorScheme = colorScheme, typography = Typography(), content = content)
}

@Preview(showBackground = true)
@Composable
fun PreviewVault() {
    BlueVaultTheme { AuthGate(context = LocalContext.current) }
} 