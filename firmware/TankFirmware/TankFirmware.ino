/*
  TankRobot firmware baseline
  Board: ESP32-S3-DevKitC-1 v1.1
  Arduino-ESP32 core: 3.x

  Physical orientation: USB ports facing UP.
  Driver 1 / physical RIGHT / motors A+B:
    PWMA 1, AIN1 2, AIN2 42, PWMB 41, BIN1 40, BIN2 39, STBY 37
  Driver 2 / physical LEFT / motors C+D:
    PWMA 4, AIN1 5, AIN2 6, PWMB 7, BIN1 15, BIN2 16, STBY 17
  NeoPixel: GPIO38

  Network: ESP32 creates the Wi-Fi AP; Redmi joins it and connects to WS port 81.
  The Micromax joins the same AP and pairs to the Redmi brain server.

  IMPORTANT: Firmware starts disarmed, latches E-stop, limits PWM, and stops on
  WebSocket disconnect or heartbeat timeout. This baseline must be bench-tested
  with the tracks clear of the ground before normal operation.
*/

#include <WiFi.h>
#include <WebSocketsServer.h>
#include <ArduinoJson.h>
#include <Adafruit_NeoPixel.h>

// ===== USER CONFIGURATION =====
static const char* AP_SSID = "ESP32-Tank";
static const char* AP_PASSWORD = "TankControl42"; // Change this; WPA2 requires 8+ characters.
// Must exactly match ESP32_BRAIN_TOKEN in Tank Brain's Esp32Bridge.kt.
static const char* BRAIN_TOKEN = "7f3a91c2d8e64b0f9a5c31e7d2b84610";
static const IPAddress AP_IP(10, 10, 10, 10);
static const IPAddress AP_GATEWAY(10, 10, 10, 10);
static const IPAddress AP_SUBNET(255, 255, 255, 0);

// Set an individual value true if that motor runs opposite to its partner on the same track.
static const bool INVERT_RIGHT_A = false;
static const bool INVERT_RIGHT_B = false;
static const bool INVERT_LEFT_C  = false;
static const bool INVERT_LEFT_D  = false;

// Conservative software cap. Range is 0..255; the phone UI cannot override this.
static const int MAX_PWM = 120;
static const uint32_t HEARTBEAT_TIMEOUT_MS = 1200;
static const uint32_t DRIVE_COMMAND_TIMEOUT_MS = 800;
static const uint32_t STATUS_INTERVAL_MS = 500;
static const uint32_t ESTOP_FLASH_INTERVAL_MS = 500;

// ===== PIN MAP =====
static const int R_PWMA = 1;
static const int R_AIN1 = 2;
static const int R_AIN2 = 42;
static const int R_PWMB = 41;
static const int R_BIN1 = 40;
static const int R_BIN2 = 39;
static const int R_STBY = 37;

static const int L_PWMA = 4;
static const int L_AIN1 = 5;
static const int L_AIN2 = 6;
static const int L_PWMB = 7;
static const int L_BIN1 = 15;
static const int L_BIN2 = 16;
static const int L_STBY = 17;

static const int LED_PIN = 38;
static const int LED_COUNT = 1;
static const int PWM_FREQ = 18000;
static const int PWM_RESOLUTION = 8;

WebSocketsServer webSocket(81);
Adafruit_NeoPixel pixel(LED_COUNT, LED_PIN, NEO_GRB + NEO_KHZ800);

bool estopLatched = false;
bool armedRight = false;
bool armedLeft = false;
int physicalRightCommand = 0;
int physicalLeftCommand = 0;
uint32_t lastHeartbeatMs = 0;
uint32_t lastDriveCommandMs = 0;
uint32_t lastStatusMs = 0;
uint32_t lastLedMs = 0;
bool ledFlashOn = false;
uint8_t connectedClients = 0;
int authenticatedBrainClient = -1;
uint32_t lastPixelColor = 0xFFFFFFFF;

static bool brainAuthenticated() {
  return authenticatedBrainClient >= 0;
}


static int clampPwm(int value) {
  if (value > MAX_PWM) return MAX_PWM;
  if (value < -MAX_PWM) return -MAX_PWM;
  return value;
}

static void setMotor(int pwmPin, int in1, int in2, int value, bool invert) {
  int v = invert ? -value : value;
  if (v > 0) {
    digitalWrite(in1, HIGH);
    digitalWrite(in2, LOW);
  } else if (v < 0) {
    digitalWrite(in1, LOW);
    digitalWrite(in2, HIGH);
  } else {
    digitalWrite(in1, LOW);
    digitalWrite(in2, LOW);
  }
  ledcWrite(pwmPin, abs(v));
}

static void stopOutputs() {
  physicalRightCommand = 0;
  physicalLeftCommand = 0;
  setMotor(R_PWMA, R_AIN1, R_AIN2, 0, INVERT_RIGHT_A);
  setMotor(R_PWMB, R_BIN1, R_BIN2, 0, INVERT_RIGHT_B);
  setMotor(L_PWMA, L_AIN1, L_AIN2, 0, INVERT_LEFT_C);
  setMotor(L_PWMB, L_BIN1, L_BIN2, 0, INVERT_LEFT_D);
}

static void updateStandby() {
  digitalWrite(R_STBY, (!estopLatched && armedRight) ? HIGH : LOW);
  digitalWrite(L_STBY, (!estopLatched && armedLeft) ? HIGH : LOW);
}

static void disarmAll() {
  armedRight = false;
  armedLeft = false;
  stopOutputs();
  updateStandby();
}

static void setDrive(int right, int left) {
  right = clampPwm(right);
  left = clampPwm(left);
  if (estopLatched || !armedRight) right = 0;
  if (estopLatched || !armedLeft) left = 0;

  physicalRightCommand = right;
  physicalLeftCommand = left;
  updateStandby();
  setMotor(R_PWMA, R_AIN1, R_AIN2, right, INVERT_RIGHT_A);
  setMotor(R_PWMB, R_BIN1, R_BIN2, right, INVERT_RIGHT_B);
  setMotor(L_PWMA, L_AIN1, L_AIN2, left, INVERT_LEFT_C);
  setMotor(L_PWMB, L_BIN1, L_BIN2, left, INVERT_LEFT_D);
}

static void sendStatus() {
  JsonDocument doc;
  doc["type"] = "status";
  doc["clients"] = brainAuthenticated() ? 1 : 0;
  doc["estop"] = estopLatched;
  doc["armedRight"] = armedRight;
  doc["armedLeft"] = armedLeft;
  doc["physicalRight"] = physicalRightCommand;
  doc["physicalLeft"] = physicalLeftCommand;
  doc["maxPwm"] = MAX_PWM;
  doc["uptimeMs"] = millis();
  String output;
  serializeJson(doc, output);
  if (brainAuthenticated()) {
    webSocket.sendTXT((uint8_t)authenticatedBrainClient, output.c_str(), output.length());
  }
}

static void handleMessage(uint8_t client, const String& payload) {
  JsonDocument doc;
  DeserializationError error = deserializeJson(doc, payload);
  if (error) return;

  const char* type = doc["type"] | "";
  if (strcmp(type, "hello") == 0) {
    const char* token = doc["token"] | "";
    if (strcmp(token, BRAIN_TOKEN) != 0) {
      webSocket.disconnect(client);
      return;
    }
    if (authenticatedBrainClient >= 0 && authenticatedBrainClient != client) {
      // One authenticated Redmi brain connection at a time.
      webSocket.disconnect(client);
      return;
    }
    authenticatedBrainClient = client;
    disarmAll();
    lastHeartbeatMs = millis();
    sendStatus();
    return;
  }

  // No command other than the authenticated hello is accepted from other clients.
  if (authenticatedBrainClient != client) return;

  if (strcmp(type, "heartbeat") == 0) {
    lastHeartbeatMs = millis();
    return;
  }
  if (strcmp(type, "estop") == 0) {
    estopLatched = true;
    disarmAll();
    sendStatus();
    return;
  }
  if (strcmp(type, "reset_estop") == 0) {
    // Reset never arms the motors. A deliberate separate arm command is required.
    if (physicalRightCommand == 0 && physicalLeftCommand == 0) {
      estopLatched = false;
      disarmAll();
    }
    sendStatus();
    return;
  }
  if (strcmp(type, "disarm") == 0) {
    disarmAll();
    lastHeartbeatMs = millis();
    sendStatus();
    return;
  }
  if (strcmp(type, "arm") == 0) {
    if (!estopLatched && brainAuthenticated()) {
      armedRight = doc["physicalRight"] | false;
      armedLeft = doc["physicalLeft"] | false;
      stopOutputs();
      updateStandby();
    }
    lastHeartbeatMs = millis();
    sendStatus();
    return;
  }
  if (strcmp(type, "drive") == 0) {
    lastHeartbeatMs = millis();
    lastDriveCommandMs = millis();
    const int right = doc["physicalRight"] | 0;
    const int left = doc["physicalLeft"] | 0;
    setDrive(right, left);
    return;
  }
}

static void onWebSocketEvent(uint8_t client, WStype_t type, uint8_t* payload, size_t length) {
  switch (type) {
    case WStype_CONNECTED:
      connectedClients = webSocket.connectedClients();
      // A TCP/WebSocket connection is not trusted until its token-bearing hello.
      break;
    case WStype_DISCONNECTED:
      connectedClients = webSocket.connectedClients();
      if (authenticatedBrainClient == client) {
        authenticatedBrainClient = -1;
        // Loss of the authenticated Redmi brain means immediate stop and disarm.
        disarmAll();
      }
      break;
    case WStype_TEXT: {
      String message;
      message.reserve(length + 1);
      for (size_t i = 0; i < length; i++) message += (char)payload[i];
      handleMessage(client, message);
      break;
    }
    default:
      break;
  }
}

static void updateStatusLed() {
  uint32_t color = pixel.Color(255, 0, 0); // red: no authenticated brain
  if (brainAuthenticated()) color = pixel.Color(0, 0, 255); // blue: brain connected, disarmed
  if (brainAuthenticated() && (armedRight || armedLeft) && !estopLatched) {
    color = pixel.Color(0, 255, 0); // green: at least one side armed
  }
  if (estopLatched) {
    if (millis() - lastLedMs >= ESTOP_FLASH_INTERVAL_MS) {
      lastLedMs = millis();
      ledFlashOn = !ledFlashOn;
    }
    color = ledFlashOn ? pixel.Color(255, 255, 255) : pixel.Color(0, 0, 0);
  }
  if (color != lastPixelColor) {
    lastPixelColor = color;
    pixel.setPixelColor(0, color);
    pixel.show();
  }
}

void setup() {
  Serial.begin(115200);
  delay(100);

  const int outputs[] = {R_AIN1, R_AIN2, R_BIN1, R_BIN2, R_STBY,
                         L_AIN1, L_AIN2, L_BIN1, L_BIN2, L_STBY};
  for (int pin : outputs) pinMode(pin, OUTPUT);
  pinMode(R_PWMA, OUTPUT); pinMode(R_PWMB, OUTPUT);
  pinMode(L_PWMA, OUTPUT); pinMode(L_PWMB, OUTPUT);

  ledcAttach(R_PWMA, PWM_FREQ, PWM_RESOLUTION);
  ledcAttach(R_PWMB, PWM_FREQ, PWM_RESOLUTION);
  ledcAttach(L_PWMA, PWM_FREQ, PWM_RESOLUTION);
  ledcAttach(L_PWMB, PWM_FREQ, PWM_RESOLUTION);

  pixel.begin();
  pixel.setBrightness(40);
  pixel.clear();
  pixel.show();

  disarmAll();
  authenticatedBrainClient = -1;
  estopLatched = false; // Power-on state is disarmed; user must explicitly arm.

  WiFi.mode(WIFI_AP);
  WiFi.softAPConfig(AP_IP, AP_GATEWAY, AP_SUBNET);
  const bool apStarted = WiFi.softAP(AP_SSID, AP_PASSWORD, 1, false, 4);
  Serial.printf("AP start: %s\n", apStarted ? "OK" : "FAILED");
  Serial.printf("SSID: %s\n", AP_SSID);
  Serial.printf("IP: %s\n", WiFi.softAPIP().toString().c_str());

  webSocket.begin();
  webSocket.onEvent(onWebSocketEvent);
  Serial.println("TankFirmware ready. Motors DISARMED.");
}

void loop() {
  webSocket.loop();
  connectedClients = webSocket.connectedClients();

  if (connectedClients == 0) {
    if (armedRight || armedLeft || physicalRightCommand != 0 || physicalLeftCommand != 0) disarmAll();
  } else if (!brainAuthenticated()) {
    if (armedRight || armedLeft || physicalRightCommand != 0 || physicalLeftCommand != 0) disarmAll();
  } else if ((armedRight || armedLeft) && (millis() - lastHeartbeatMs > HEARTBEAT_TIMEOUT_MS)) {
    Serial.println("Brain heartbeat timeout: stopping and disarming");
    disarmAll();
  } else if ((physicalRightCommand != 0 || physicalLeftCommand != 0) &&
             (millis() - lastDriveCommandMs > DRIVE_COMMAND_TIMEOUT_MS)) {
    Serial.println("Drive dead-man timeout: stopping and disarming");
    disarmAll();
  }

  if (millis() - lastStatusMs >= STATUS_INTERVAL_MS) {
    lastStatusMs = millis();
    sendStatus();
  }
  updateStatusLed();
  delay(2);
}
