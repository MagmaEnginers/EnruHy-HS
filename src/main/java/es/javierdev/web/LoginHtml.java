package es.javierdev.web;

/**
 * LoginHtml — Página de login del panel.
 *
 * Características de seguridad:
 *  - Sin autocompletado de contraseña (autocomplete="new-password")
 *  - Cabecera CSP generada en el servidor
 *  - Muestra intentos restantes y tiempo de bloqueo
 *  - Rate limit visual (feedback inmediato al usuario)
 *  - No revela si el usuario existe (mensaje genérico en error)
 */
public class LoginHtml {

    public static String generate(String errorMsg, int remainingAttempts, long lockoutSeconds) {
        String errorBlock = "";

        if (lockoutSeconds > 0) {
            long mins = lockoutSeconds / 60;
            long secs = lockoutSeconds % 60;
            errorBlock = String.format("""
                <div class="alert alert-locked">
                  🔒 IP bloqueada por demasiados intentos.<br>
                  Espera <strong id="countdown">%dm %02ds</strong> para volver a intentarlo.
                </div>
                <script>
                  let s = %d;
                  const el = document.getElementById('countdown');
                  const iv = setInterval(() => {
                    s--;
                    if (s <= 0) { clearInterval(iv); location.reload(); return; }
                    el.textContent = Math.floor(s/60) + 'm ' + String(s%%60).padStart(2,'0') + 's';
                  }, 1000);
                </script>
                """, mins, secs, lockoutSeconds);
        } else if (errorMsg != null && !errorMsg.isBlank()) {
            String attemptsHint = remainingAttempts > 0
                    ? String.format(" (%d intento%s restante%s)",
                    remainingAttempts,
                    remainingAttempts == 1 ? "" : "s",
                    remainingAttempts == 1 ? "" : "s")
                    : "";
            errorBlock = String.format("""
                <div class="alert alert-error">
                  ⚠ %s%s
                </div>
                """, errorMsg, attemptsHint);
        }

        return """
<!DOCTYPE html>
<html lang="es">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="X-UA-Compatible" content="IE=edge">
<title>ServerMonitor — Login</title>
<style>
:root{
  --bg:#0d1117;--sf:#161b22;--bd:#30363d;
  --green:#56d364;--blue:#79c0ff;--red:#f85149;--warn:#d29922;
  --muted:#8b949e;--text:#e6edf3;--r:12px
}
*{box-sizing:border-box;margin:0;padding:0;font-family:'Segoe UI',system-ui,sans-serif}
body{
  background:var(--bg);color:var(--text);min-height:100vh;
  display:flex;align-items:center;justify-content:center;
  background-image:radial-gradient(ellipse at 50%% 0%%, rgba(121,192,255,.07) 0%%, transparent 60%%);
}

.card{
  background:var(--sf);border:1px solid var(--bd);border-radius:var(--r);
  padding:36px 32px;width:100%%;max-width:380px;
  box-shadow:0 20px 60px rgba(0,0,0,.5);
}

.logo{
  display:flex;align-items:center;justify-content:center;gap:10px;
  margin-bottom:28px;
}
.logo-dot{
  width:11px;height:11px;border-radius:50%;
  background:var(--green);box-shadow:0 0 10px var(--green);
  animation:pulse 2s infinite;
}
@keyframes pulse{0%%,100%%{opacity:1}50%%{opacity:.3}}
.logo-title{font-size:1.2rem;font-weight:700}
.logo-sub{font-size:.75rem;color:var(--muted);text-align:center;margin-top:-20px;margin-bottom:24px}

label{
  display:block;font-size:.78rem;font-weight:600;color:var(--muted);
  text-transform:uppercase;letter-spacing:.07em;margin-bottom:6px;
}
input{
  width:100%%;padding:10px 14px;border-radius:8px;
  background:#0d1117;border:1px solid var(--bd);
  color:var(--text);font-size:.95rem;outline:none;
  transition:border-color .2s;
}
input:focus{border-color:var(--blue);}
.field{margin-bottom:18px;}

.btn-login{
  width:100%%;padding:11px;border-radius:8px;border:none;
  background:var(--blue);color:#000;font-size:.95rem;font-weight:700;
  cursor:pointer;transition:opacity .2s,transform .1s;margin-top:4px;
}
.btn-login:hover{opacity:.88}
.btn-login:active{transform:scale(.98)}
.btn-login:disabled{opacity:.5;cursor:not-allowed}

.alert{
  border-radius:8px;padding:12px 14px;margin-bottom:18px;
  font-size:.83rem;line-height:1.5;
}
.alert-error{background:rgba(248,81,73,.12);border:1px solid rgba(248,81,73,.3);color:#ff8080}
.alert-locked{background:rgba(210,153,34,.1);border:1px solid rgba(210,153,34,.3);color:var(--warn)}

.footer-note{
  text-align:center;font-size:.72rem;color:var(--muted);margin-top:20px;
}
.shield{font-size:1.5rem;display:block;margin-bottom:4px;}
</style>
</head>
<body>

<div class="card">
  <div class="logo">
    <span class="logo-dot"></span>
    <span class="logo-title">ServerMonitor</span>
  </div>
  <p class="logo-sub">Panel de administración · HubSocial Network</p>

  %ERROR_BLOCK%

  <form method="POST" action="/auth/login" autocomplete="off">
    <div class="field">
      <label for="user">Usuario</label>
      <input
        id="user" name="user" type="text"
        autocomplete="username"
        placeholder="admin"
        required
        %LOCKED%
      >
    </div>
    <div class="field">
      <label for="pass">Contraseña</label>
      <input
        id="pass" name="pass" type="password"
        autocomplete="new-password"
        placeholder="••••••••"
        required
        %LOCKED%
      >
    </div>
    <button class="btn-login" type="submit" %LOCKED%>
      Entrar al panel
    </button>
  </form>

  <div class="footer-note">
    <span class="shield">🔒</span>
    Conexión protegida · Token de sesión 8h<br>
    Máx. 5 intentos por IP · Bloqueo 15 min
  </div>
</div>

</body>
</html>
"""
                .replace("%ERROR_BLOCK%", errorBlock)
                .replace("%LOCKED%", lockoutSeconds > 0 ? "disabled" : "");
    }
}