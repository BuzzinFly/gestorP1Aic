import java.net.HttpURLConnection
import java.net.URL

def SCRIPT_VERSION = "2026-02-03-test-v2-no-config-get"

def logInfo = { String msg -> try { logger?.info(msg) ?: println("INFO  " + msg) } catch (ignored) { println("INFO  " + msg) } }

def cfgVal = { String key -> try { return configuration[key] } catch (ignored) { return null } }
def cfgStr = { String key ->
    def v = cfgVal(key)
    if (v == null || "${v}".trim().isEmpty()) return null
    return "${v}".trim()
}

def baseUrl = cfgStr("apiBaseUrl")
if (!baseUrl) baseUrl = cfgStr("serviceAddress")
def apiKey = cfgStr("apiKey")

if (!baseUrl) throw new IllegalArgumentException("Missing apiBaseUrl/serviceAddress")

def testUrl = baseUrl + "/api/v1/alumnos/obtener-correo-comunidadunir?idAlumno=000000"
logInfo("TestScript (${SCRIPT_VERSION}) GET " + testUrl)

HttpURLConnection conn = (HttpURLConnection) new URL(testUrl).openConnection()
conn.setRequestMethod("GET")
conn.setRequestProperty("Accept", "*/*")
if (apiKey) conn.setRequestProperty("x-api-key", apiKey)

int status = conn.getResponseCode()
logInfo("TestScript status=" + status)

// 200/401/404 all prove connectivity + header wiring
if (!(status in [200, 401, 404])) throw new RuntimeException("Unexpected status: " + status)
