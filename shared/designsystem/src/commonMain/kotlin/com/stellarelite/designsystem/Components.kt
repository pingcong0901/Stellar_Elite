package com.stellarelite.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.stellarelite.core.model.AppLanguage
import com.stellarelite.core.model.DialCode
import com.stellarelite.core.model.PhoneNumbers
import com.stellarelite.designsystem.resources.Res
import com.stellarelite.designsystem.resources.brand_logo
import org.jetbrains.compose.resources.painterResource

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false) {
    Button(onClick = onClick, enabled = enabled && !loading, modifier = modifier.fillMaxWidth().height(52.dp)) {
        if (loading) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        else Text(text, fontWeight = FontWeight.SemiBold)
    }
}

/** 状态小标签，颜色由调用方根据业务状态决定，designsystem 不依赖业务模型。 */
@Composable
fun StatusChip(label: String, color: Color, modifier: Modifier = Modifier) {
    Surface(color = color.copy(alpha = 0.15f), contentColor = color, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

@Composable
fun ErrorText(message: String?) {
    if (message != null) Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

/**
 * 三端共用的邮箱登录/注册页。只负责 UI，登录逻辑由各端通过回调注入。
 * 注册需填国际手机号（区号 + 本地号码，提交前转成 E.164）。
 * @param allowSignUp 后台端传 false（管理员账号不开放注册）。
 */
@Composable
fun AuthScreen(
    title: String,
    subtitle: String,
    allowSignUp: Boolean,
    loading: Boolean,
    error: String?,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onSignIn: (email: String, password: String) -> Unit,
    onSignUp: (email: String, password: String, fullName: String, phoneE164: String) -> Unit,
) {
    val t = strings
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var dial by remember { mutableStateOf(PhoneNumbers.dialCodes.first()) }
    var localPhone by remember { mutableStateOf("") }
    var signUpMode by remember { mutableStateOf(false) }
    val phoneE164 = PhoneNumbers.toE164(dial.dial, localPhone)

    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            LanguageSwitch(language, onLanguageChange, Modifier.align(Alignment.End))
            Image(
                painter = painterResource(Res.drawable.brand_logo),
                contentDescription = t.appName,
                modifier = Modifier.size(120.dp).align(Alignment.CenterHorizontally),
            )
            Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            if (signUpMode) {
                OutlinedTextField(fullName, { fullName = it }, label = { Text(t.fullName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DialCodePicker(dial, language) { dial = it }
                    OutlinedTextField(
                        localPhone, { localPhone = it.filter { c -> c.isDigit() || c in " -+()" } },
                        label = { Text(t.phone) }, singleLine = true,
                        isError = localPhone.isNotBlank() && phoneE164 == null,
                        supportingText = if (localPhone.isNotBlank() && phoneE164 == null) ({ Text(t.phoneInvalid) }) else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.weight(1f),
                    )
                }
            }
            OutlinedTextField(
                email, { email = it.trim() }, label = { Text(t.email) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                password, { password = it }, label = { Text(t.password) }, singleLine = true,
                supportingText = if (signUpMode) ({ Text(t.passwordRule) }) else null,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
            )
            ErrorText(error)
            PrimaryButton(
                text = if (signUpMode) t.signUp else t.signIn,
                loading = loading,
                enabled = email.isNotBlank() && password.length >= 6 && (!signUpMode || (fullName.isNotBlank() && phoneE164 != null)),
                onClick = {
                    if (!signUpMode) onSignIn(email, password)
                    else if (phoneE164 != null) onSignUp(email, password, fullName.trim(), phoneE164)
                },
            )
            if (allowSignUp) {
                TextButton(onClick = { signUpMode = !signUpMode }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(if (signUpMode) t.toSignIn else t.toSignUp)
                }
            }
        }
    }
}

/** 中文 / English 切换。 */
@Composable
fun LanguageSwitch(language: AppLanguage, onChange: (AppLanguage) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        AppLanguage.entries.forEach { lang ->
            FilterChip(selected = lang == language, onClick = { onChange(lang) }, label = { Text(lang.nativeName()) })
        }
    }
}

fun AppLanguage.nativeName() = when (this) {
    AppLanguage.ZH -> "中文"
    AppLanguage.EN -> "English"
}

@Composable
private fun DialCodePicker(selected: DialCode, language: AppLanguage, onSelect: (DialCode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.height(56.dp)) { Text("${selected.iso} ${selected.dial}") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            PhoneNumbers.dialCodes.forEach { code ->
                DropdownMenuItem(
                    text = { Text("${code.dial}  ${code.name(language)}") },
                    onClick = { onSelect(code); open = false },
                )
            }
        }
    }
}
