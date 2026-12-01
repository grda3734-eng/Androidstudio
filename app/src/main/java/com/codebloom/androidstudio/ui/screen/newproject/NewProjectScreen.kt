package com.codebloom.androidstudio.ui.screen.newproject


import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewProjectScreen(
    onCreated: (String) -> Unit = {},
    onBack: () -> Unit = {},
    viewModel: NewProjectViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.success, state.createdPath) {
        val path = state.createdPath
        if (state.success && !path.isNullOrBlank()) {
            onCreated(path)
            viewModel.consumeSuccess()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("New Project", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::onNameChange,
                label = { Text("Project Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                isError = state.error != null && state.name.isBlank()
            )

            OutlinedTextField(
                value = state.packageName,
                onValueChange = viewModel::onPackageChange,
                label = { Text("Package Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                isError = state.error?.contains("Package") == true
            )

            Text("Minimum SDK", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(21, 23, 24, 26).forEach { api ->
                    FilterChip(
                        selected = state.minSdk == api,
                        onClick = { viewModel.onMinSdkChange(api) },
                        label = { Text("API $api") }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(28, 29, 30, 31).forEach { api ->
                    FilterChip(
                        selected = state.minSdk == api,
                        onClick = { viewModel.onMinSdkChange(api) },
                        label = { Text("API $api") }
                    )
                }
            }

            Text("Target SDK", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(33, 34).forEach { api ->
                    FilterChip(
                        selected = state.targetSdk == api,
                        onClick = { viewModel.onTargetSdkChange(api) },
                        label = { Text("API $api") }
                    )
                }
            }

            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = { viewModel.create() },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isCreating
            ) {
                if (state.isCreating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Create Project", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
