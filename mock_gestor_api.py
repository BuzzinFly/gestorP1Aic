import os
from fastapi import FastAPI, Query, Header, HTTPException
from fastapi.responses import PlainTextResponse

app = FastAPI()

API_KEY = os.getenv("UNIR_API_KEY", "test-key")
API_KEY_HEADER = os.getenv("UNIR_API_KEY_HEADER", "x-api-key").lower()

# Simple in-memory mapping for test
EMAILS = {
    "719521": "luis.ortiz@comunidad.unir.net",
    "123456": "ana.garcia@comunidad.unir.net",
}

@app.get("/api/v1/alumnos/obtener-correo-comunidadunir", response_class=PlainTextResponse)
def obtener_correo_comunidadunir(
    idAlumno: str = Query(...),
    x_api_key: str | None = Header(default=None),
):
    # Accept header name x-api-key (FastAPI maps it to x_api_key)
    # If you need a different header name, easiest is keep x-api-key for tests.
    if x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid API key")

    email = EMAILS.get(idAlumno)
    if not email:
        # You can choose 404 or 200 with empty; here: 404
        raise HTTPException(status_code=404, detail="Alumno not found")

    return email

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=int(os.getenv("PORT", "8089")))
