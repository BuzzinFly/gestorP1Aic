import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

import org.identityconnectors.framework.common.objects.*
import org.identityconnectors.framework.common.objects.filter.Filter
import org.identityconnectors.framework.common.objects.filter.EqualsFilter
import org.identityconnectors.framework.common.objects.filter.AndFilter
import org.identityconnectors.framework.common.exceptions.ConnectorException

def SCRIPT_VERSION = "2026-02-03-search-v7-final-handler-closure"

// -------------------- logging helpers --------------------
def logInfo  = { String msg -> try { logger?.info(msg)  ?: println("INFO  " + msg) } catch (ignored) { println("INFO  " + msg) } }
def logDebug = { String msg -> try { logger?.debug(msg) ?: println("DEBUG " + msg) } catch (ignored) { println("DEBUG " + msg) } }
def logWarn  = { String msg -> try { logger?.warn(msg)  ?: println("WARN  " + msg) } catch (ignored) { println("WARN  " + msg) } }
def logError = { String msg, Throwable t = null ->
    try {
        if (logger != null) {
            if (t != null) logger.error(msg, t) else logger.error(msg)
        } else {
            println("ERROR " + msg + (t != null ? ("\n" + t.toString()) : ""))
        }
    } catch (ignored) {
        println("ERROR " + msg + (t != null ? ("\n" + t.toString()) : ""))
    }
}

def redactHeaderValue = { String headerName, String headerValue ->
    if (headerName == null) return headerValue
    def hn = headerName.toLowerCase()
    if (hn == "x-api-key" || hn == "authorization") {
        if (headerValue == null) return null
        if (headerValue.length() <= 6) return "***REDACTED***"
        return headerValue.substring(0, 3) + "...***REDACTED***"
    }
    return headerValue
}

// -------------------- configuration helpers --------------------
def cfgVal = { String key -> try { return configuration[key] } catch (ignored) { return null } }
def cfgStr = { String key, boolean required = true ->
    def v = cfgVal(key)
    if (v == null || "${v}".trim().isEmpty()) {
        if (required) throw new IllegalArgumentException("Missing required configuration property: ${key}")
        return null
    }
    return "${v}".trim()
}
def cfgInt = { String key, int defaultValue ->
    def v = cfgVal(key)
    if (v == null) return defaultValue
    try { return Integer.parseInt("${v}") } catch (ignored) { return defaultValue }
}

// -------------------- filter parsing --------------------
def extractIdAlumnoFromFilter
extractIdAlumnoFromFilter = { Filter f ->
    if (f == null) return null

    if (f instanceof EqualsFilter) {
        def attr = f.getAttribute()
        def name = attr?.getName()
        def val = (attr != null) ? AttributeUtil.getSingleValue(attr) : null

        logDebug("Filter EqualsFilter on '${name}' value='${val}'")

        if (name != null && (
                name.equalsIgnoreCase("frIndexedString4") ||
                name.equalsIgnoreCase("__UID__") ||
                name.equalsIgnoreCase("__NAME__") ||
                name.equalsIgnoreCase("idAlumno")
        )) {
            return val == null ? null : "${val}".trim()
        }
    }

    if (f instanceof AndFilter) {
        def subs = f.getFilters()
        logDebug("Filter AndFilter with ${subs?.size() ?: 0} subfilters")
        for (def sub : subs) {
            def candidate = extractIdAlumnoFromFilter(sub)
            if (candidate != null) return candidate
        }
    }

    return null
}

// -------------------- header parsing --------------------
def normalizeHeaderToken = { String s ->
    if (s == null) return null
    def t = s.trim()
    if (t.startsWith("[")) t = t.substring(1).trim()
    if (t.endsWith("]")) t = t.substring(0, t.length() - 1).trim()
    return t
}

def parseHeaderLine = { String line ->
    if (line == null) return null
    def s = line.trim()
    if (s.isEmpty()) return null

    String name
    String value

    if (s.contains(":")) {
        def parts = s.split(":", 2)
        name = parts[0]
        value = (parts.length > 1) ? parts[1] : ""
    } else if (s.contains("=")) {
        def parts = s.split("=", 2)
        name = parts[0]
        value = (parts.length > 1) ? parts[1] : ""
    } else {
        return null
    }

    name = normalizeHeaderToken(name)
    value = normalizeHeaderToken(value)

    if (name == null || name.trim().isEmpty()) return null
    return [name: name.trim(), value: (value ?: "").trim()]
}

def expandHeaderLines = { def hdrs ->
    if (hdrs == null) return []

    // Preferred: a real JSON array -> Java/Groovy Collection
    if (hdrs instanceof Collection) {
        return hdrs.collect { it == null ? null : "${it}".trim() }.findAll { it && !it.isEmpty() }
    }

    // Sometimes comes back as a single String like: "[a: b, c: d]"
    def s = "${hdrs}".trim()
    if (s.isEmpty()) return []

    if (s.startsWith("[") && s.endsWith("]") && s.contains(",")) {
        def inner = s.substring(1, s.length() - 1)
        return inner.split(/\s*,\s*/).collect { it.trim() }.findAll { it && !it.isEmpty() }
    }

    // Otherwise treat as a single header line
    return [s]
}

def applyDefaultHeaders = { HttpURLConnection conn ->
    def hdrs = cfgVal("defaultRequestHeaders")
    def lines = expandHeaderLines(hdrs)

    if (lines.isEmpty()) {
        logWarn("defaultRequestHeaders not set/empty; request will be sent without configured headers (x-api-key may be missing).")
        return
    }

    for (def line : lines) {
        def parsed = parseHeaderLine(line)
        if (parsed == null) continue
        conn.setRequestProperty(parsed.name, parsed.value)
        logDebug("Applied header '${parsed.name}'='${redactHeaderValue(parsed.name, parsed.value)}'")
    }
}

// -------------------- HTTP GET --------------------
def httpGet = { String urlString, int connectTimeoutMs, int readTimeoutMs ->
    logInfo("HTTP GET ${urlString} (connectTimeoutMs=${connectTimeoutMs}, readTimeoutMs=${readTimeoutMs})")

    HttpURLConnection conn = (HttpURLConnection) new URL(urlString).openConnection()
    conn.setRequestMethod("GET")
    conn.setConnectTimeout(connectTimeoutMs)
    conn.setReadTimeout(readTimeoutMs)

    applyDefaultHeaders(conn)

    if (conn.getRequestProperty("Accept") == null) {
        conn.setRequestProperty("Accept", "*/*")
    }

    int status = conn.getResponseCode()
    InputStream is = (status >= 200 && status < 300) ? conn.getInputStream() : conn.getErrorStream()
    String body = (is != null) ? is.getText("UTF-8") : ""

    logInfo("HTTP response status=${status}, bytes=${body?.getBytes('UTF-8')?.length ?: 0}")
    return [status: status, body: body]
}

// -------------------- response parsing --------------------
def parseEmail = { String body ->
    if (body == null) return null
    def trimmed = body.trim()
    if ((trimmed.startsWith("\"") && trimmed.endsWith("\"")) || (trimmed.startsWith("'") && trimmed.endsWith("'"))) {
        trimmed = trimmed.substring(1, trimmed.length() - 1).trim()
    }
    return trimmed.isEmpty() ? null : trimmed
}

// -------------------- emit result --------------------
// In your tenant/runtime, 'handler' is a Groovy closure. Emit results by calling it.
def emitResult = { ConnectorObject obj ->
    if (binding?.hasVariable("handler") && handler != null) {
        // handler is a Closure in this runtime
        handler.call(obj)   // or: handler(obj)
        logInfo("Emitted result via handler.call(obj).")
        return
    }
    throw new ConnectorException("No 'handler' callback found to emit search results.")
}

// -------------------- main --------------------
try {
    logInfo("SearchScript (${SCRIPT_VERSION}) starting. objectClass='${objectClass?.getObjectClassValue()}' filter='${filter}'")

    if (objectClass == null) return

    def ocVal = objectClass.getObjectClassValue()
    if (!(ObjectClass.ACCOUNT.equals(objectClass) || "__ACCOUNT__".equalsIgnoreCase(ocVal))) {
        logWarn("Unsupported objectClass='${ocVal}'. Only ACCOUNT/__ACCOUNT__ supported. Returning no results.")
        return
    }

    def serviceAddress = cfgStr("serviceAddress", true)
    def connectTimeoutMs = cfgInt("connectTimeoutMs", 10000)
    def readTimeoutMs = cfgInt("readTimeoutMs", 20000)

    def idAlumno = extractIdAlumnoFromFilter(filter)
    logInfo("Resolved idAlumno='${idAlumno}' from filter")

    if (idAlumno == null || idAlumno.trim().isEmpty()) return

    def encoded = URLEncoder.encode(idAlumno, "UTF-8")
    def url = "${serviceAddress}/api/v1/alumnos/obtener-correo-comunidadunir?idAlumno=${encoded}"

    def resp = httpGet(url, connectTimeoutMs, readTimeoutMs)

    // 404 = no record for that alumno -> no connector result
    if (resp.status == 404) {
        logWarn("API returned 404 (not found) for idAlumno='${idAlumno}'. Returning no results.")
        return
    }

    if (resp.status < 200 || resp.status >= 300) {
        logError("API call failed status=${resp.status}. Body (truncated)='${resp.body?.take(500)}'")
        throw new ConnectorException("API call failed (${resp.status}). Body: ${resp.body}")
    }

    def email = parseEmail(resp.body)
    logInfo("Parsed email='${email}' for idAlumno='${idAlumno}'")

    if (!email) return

    def b = new ConnectorObjectBuilder()
    b.setObjectClass(ObjectClass.ACCOUNT)
    b.setUid(idAlumno)
    b.setName(idAlumno)
    b.addAttribute(AttributeBuilder.build("frIndexedString9", email))

    emitResult(b.build())

} catch (Throwable t) {
    logError("SearchScript failed: ${t.getClass().getName()}: ${t.getMessage()}", t)
    throw t
}
