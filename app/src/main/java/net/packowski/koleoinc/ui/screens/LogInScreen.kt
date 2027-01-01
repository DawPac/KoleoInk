package net.packowski.koleoinc.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.ButtonMMD
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.text_field.TextFieldMMD
import net.packowski.koleoinc.R

@Composable
fun LogInScreen(loading: Boolean, error: String?, onLogin: (String, String) -> Unit) {
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TextMMD("KoleoInk")
        TextMMD("100% miłości do kolei.")
        Spacer(modifier = Modifier.weight(1f))
        TextMMD(stringResource(R.string.login))
        TextFieldMMD(
            value = login,
            onValueChange = { login = it },
            singleLine = true
        )
        Spacer(modifier = Modifier.height(32.dp))
        TextMMD(stringResource(R.string.password))
        TextFieldMMD(
            value = password,
            onValueChange = { password = it },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )
        Spacer(modifier = Modifier.weight(1f))
        error?.let {
            TextMMD(it)
            Spacer(modifier = Modifier.height(16.dp))
        }
        ButtonMMD({ onLogin(login, password) }, modifier = Modifier.fillMaxWidth()) {
            TextMMD(if (loading) stringResource(R.string.logging) else stringResource(R.string.to_login))
        }
    }
}
