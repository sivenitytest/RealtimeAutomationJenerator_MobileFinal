#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "Usage: $0 /path/to/corporate-root.cer"
  echo "Import your org root CA (from IT or browser export), then uncomment trustStore lines in gradle.properties."
  exit 1
fi

CERT_FILE="$1"
TRUSTSTORE="${HOME}/.gradle/corporate-truststore.jks"
mkdir -p "${HOME}/.gradle"

if [[ ! -f "${CERT_FILE}" ]]; then
  echo "Certificate file not found: ${CERT_FILE}"
  exit 1
fi

keytool -importcert -noprompt \
  -alias corporate-root \
  -file "${CERT_FILE}" \
  -keystore "${TRUSTSTORE}" \
  -storepass changeit

echo ""
echo "Created: ${TRUSTSTORE}"
echo "Add to gradle.properties (project or ~/.gradle/gradle.properties):"
echo "systemProp.javax.net.ssl.trustStore=${TRUSTSTORE}"
echo "systemProp.javax.net.ssl.trustStorePassword=changeit"
echo ""
echo "Then re-run: ./gradlew :automation:test --tests com.example.myapplication.automation.smoke.AppSmokeTest"
