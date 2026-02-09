# gestorP1AICConnector

Mock API and connector scripts used to test an HTTP integration that resolves `idAlumno` to a Comunidad UNIR email.

## Project Structure

- `mock_gestor_api.py`: FastAPI mock service with the endpoint used by the connector.
- `SearchScript.groovy`: Main connector search script that calls the mock API and maps response to `frIndexedString9`.
- `TestScript.groovy`: Lightweight connectivity/header test script.
- `.env.example`: Safe environment variable template (no secrets).
- `requirements.txt`: Python dependencies for running the mock API.

## Prerequisites

- Python 3.10+ (3.11 recommended)
- `pip`
- Optional: `gh` (GitHub CLI) if you want to create/push repos from terminal

## Build / Setup

1. Create and activate a virtual environment.

```bash
python3 -m venv .venv
source .venv/bin/activate
```

2. Install dependencies.

```bash
pip install -r requirements.txt
```

3. Create your local environment file.

```bash
cp .env.example .env
```

4. Edit `.env` with your real values.

```dotenv
UNIR_API_KEY=replace-with-real-key
UNIR_API_KEY_HEADER=x-api-key
PORT=8089
```

## Run

1. Load environment variables from `.env`.

```bash
set -a
source .env
set +a
```

2. Start the API.

```bash
python mock_gestor_api.py
```

The server runs at:

- `http://localhost:8089` (or `PORT` from `.env`)

## API Endpoint

- `GET /api/v1/alumnos/obtener-correo-comunidadunir?idAlumno=<value>`
- Required header: `x-api-key: <UNIR_API_KEY>`

Example success request:

```bash
curl -i \
  -H "x-api-key: test-key" \
  "http://localhost:8089/api/v1/alumnos/obtener-correo-comunidadunir?idAlumno=719521"
```

Expected response:

- `200` with plain text email for known IDs (`719521`, `123456` in current mock data)
- `401` for missing/invalid API key
- `404` for unknown `idAlumno`

## Test

### Manual API tests (curl)

Successful lookup:

```bash
curl -i -H "x-api-key: test-key" \
  "http://localhost:8089/api/v1/alumnos/obtener-correo-comunidadunir?idAlumno=123456"
```

Unauthorized:

```bash
curl -i \
  "http://localhost:8089/api/v1/alumnos/obtener-correo-comunidadunir?idAlumno=123456"
```

Not found:

```bash
curl -i -H "x-api-key: test-key" \
  "http://localhost:8089/api/v1/alumnos/obtener-correo-comunidadunir?idAlumno=000000"
```

### Connector script testing notes

- `SearchScript.groovy` expects the following connector config keys:
  - `serviceAddress` (required)
  - `defaultRequestHeaders` (recommended, includes `x-api-key`)
  - `connectTimeoutMs` (optional)
  - `readTimeoutMs` (optional)
- `TestScript.groovy` uses:
  - `apiBaseUrl` or `serviceAddress`
  - `apiKey` (optional; required if API key auth enabled)

## Security / Secrets Handling

- `.env` is excluded by `.gitignore` and must never be committed.
- `.env.example` is safe to commit and should only include placeholders/sample values.
- If a secret was ever committed by mistake, rotate it immediately.

## GitHub Publish (Public Repo)

If you want to publish this folder as a new public repository:

```bash
git init
git add .
git commit -m "Initial commit"
gh repo create gestorP1AICConnector --public --source . --remote origin --push
```

If the repo name already exists, replace it with another name.
