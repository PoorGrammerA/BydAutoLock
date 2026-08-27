# BYD AutoLock

> **Unofficial proximity auto-lock/unlock utility for BYD vehicles**  
> **BYD 차량을 위한 비공식 근접 자동 문열림/잠금 유틸리티**

---

## ⚖️ Disclaimer (면책 조항)

This is an **unofficial, community-driven, non-commercial** project developed purely for educational and research purposes. It is **NOT** affiliated with, endorsed by, or connected to BYD Auto or BYD Company in any way.     

**Use this software at your own risk.** The developer is not responsible for any damage or warranty void caused by using this application.

This application was created through **reverse engineering** of the official BYD APIs and Bluetooth protocols. It is heavily inspired by and based on the open-source work from [jkaberg/pyBYD](https://github.com/jkaberg/pyBYD).

---

(본 프로젝트는 개인의 학습 및 연구 목적으로 개발된 **비공식, 비상업적** 프로젝트입니다. BYD 자동차 및 BYD 본사와는 어떠한 법적·상업적 연관도 없습니다. **본 프로그램 사용으로 인해 발생하는 모든 책임은 사용자에게 있으며**, 개발자는 본 프로그램 사용으로 인한 어떠한 피해나 보증 무효에 대해서도 책임지지 않습니다.)

(본 애플리케이션은 공식 BYD API에 대한 **리버스 엔지니어링**을 통해 제작되었습니다. [jkaberg/pyBYD](https://github.com/jkaberg/pyBYD) 오픈소스 프로젝트를 기반으로 구현되었습니다.)

---

BYD AutoLock is an Android application designed for BYD vehicles to monitor the Bluetooth signal strength (RSSI) of your vehicle and automatically lock or unlock the doors based on your proximity. 


## 🔵 BLE Version Available / BLE 방식 프로젝트

A newer experimental version of this project is also available that uses **BYD Watch-style Bluetooth Low Energy (BLE) authentication and direct vehicle control**.

👉 **[BYD BLE AutoLock](https://github.com/PoorGrammerA/BydBleAutoLock)**

Unlike this project, which primarily controls the vehicle through BYD's reverse-engineered **REST / Cloud APIs**, the BLE version communicates directly with the vehicle over Bluetooth whenever possible.

The BLE project includes:

- BYD Watch-style QR provisioning
- Pure-Java `dkey` BLE authentication
- Direct BLE lock/unlock and vehicle control
- BLE-first control with REST API fallback
- Android Keystore-backed protection for BLE key material and server credentials

The BLE implementation is currently a **proof of concept** and has been validated primarily with the Korean (`KR`) Watch API flow on a BYD ATTO 3. See the BLE project's README for supported regions, limitations, and security notes.

---

이 프로젝트와 별도로 **BYD Watch 방식의 Bluetooth Low Energy(BLE) 인증 및 차량 직접 제어**를 사용하는 새로운 실험적 버전도 공개되어 있습니다.

👉 **[BYD BLE AutoLock](https://github.com/PoorGrammerA/BydBleAutoLock)**

현재 프로젝트가 주로 리버스 엔지니어링된 BYD **REST / Cloud API**를 통해 차량을 제어하는 방식인 것과 달리, BLE 버전은 가능한 경우 **스마트폰과 차량이 Bluetooth로 직접 통신하여 차량을 제어**합니다.

BLE 프로젝트에는 다음 기능이 포함되어 있습니다.

- BYD Watch 방식 QR 프로비저닝
- Pure-Java `dkey` BLE 인증
- BLE를 통한 직접 문열림/잠금 및 차량 제어
- BLE 우선 제어 및 필요 시 REST API fallback
- Android Keystore를 이용한 BLE 키 및 서버 인증정보 보호

BLE 구현은 현재 **Proof of Concept(PoC)** 단계이며, 주로 한국(`KR`) Watch API와 BYD ATTO 3 조합에서 검증되었습니다. 지원 범위, 제한 사항 및 보안 관련 내용은 BLE 프로젝트의 README를 참고해 주세요.


## 🏗️ Architecture
The app operates via a background service (`AutoLockForegroundService`) that:
1.  **Continuous / Smart BLE Scanning**: Uses Bluetooth Low Energy (BLE) scanning to continuously monitor the vehicle's signal strength.
2.  **Geofencing & Motion Sensing**: Integrates with Google Play Services Geofencing and device motion sensors to automatically pause scanning when far away from the car or when stationary, significantly saving battery.
3.  **Cloud API Integration**: Securely interacts with BYD's cloud infrastructure (reverse-engineered APIs) to send unlock/lock and climate control commands.

## ✨ Key Features & Logic

### 1. Proximity Auto Unlock / Lock
- Monitors Bluetooth RSSI thresholds configured by the user.
- When the phone gets close (RSSI exceeds the unlock threshold), it triggers the **Unlock** command via the cloud API.
- When the phone moves away (RSSI drops below the lock threshold), it triggers the **Lock** command.
- Includes hysteresis and debouncing logic to prevent repeated rapid lock/unlock loops.
- **Signal Stability**: Utilizes Linear Regression filtering on the RSSI window to reject sudden outliers (signal spikes/drops).
- **Grace Period**: Implements a 2-minute safety grace period upon sudden BLE signal loss before enforcing a safety lock, preventing accidental locking due to temporary interference.
- **Driving State Detection**: Ignores the EPB (Electronic Parking Brake) state when determining if the car is driving, allowing proximity actions even when the car is parked with the EPB released.

### 2. Smart Battery Management
- **Geofencing**: If Geofencing is enabled, the app completely stops scanning when you are more than 200m away from the car.
- **Dynamic Scanning**: Defaults to the user-selected scan mode (e.g. `Low Latency`) and locks to it during connection, avoiding rapid restarts that trigger Android's BLE scan block.
- **Stationary Detection**: Uses device sensors to sleep the scanner if the phone is stationary for 5 minutes. Resumes automatically on significant motion detection.

### 3. Automatic Climate Control
- Option to automatically start the A/C when the vehicle is unlocked via proximity.
- Option to automatically stop the A/C when the vehicle is locked via proximity.
- *Note: Granular A/C temperature selection UI is temporarily hidden in the current build while backend parameters are optimized. Standard toggle functionality remains active.*

### 4. Robust BLE Scan Recovery & Watchdog
- **Screen-On Recovery**: Dynamically listens to system screen-on broadcasts to force-refresh scanning, immediately reviving any sleeping or OS-deactivated scans when the user checks their phone.
- **Background Watchdog**: A periodic 5-minute watchdog timer refreshes and restarts the BLE scanner when disconnected, ensuring reliability over long background runs.
- **Failure Auto-Retry**: Detects scanning errors (`onScanFailed`), resets variables, and automatically retries scanning after 10 seconds.
- **Throttling Protection**: Restricts force-restarts to sparse lifecycle events (screen-on, connection drop, watchdog) to remain well below Android's throttling threshold (5 times/30 seconds).

### 5. Offline Debug Log DB & UI
- **User Toggle**: Debug logging can be manually toggled on/off from the main UI.
- **Size-Capped SQLite DB**: Local SQLite database storing critical BLE, Geofence, and API status transitions (automatically capped at 5,000 rows, under 1MB).
- **Log Aggregation**: RSSI logs are aggregated over 10-second intervals to prevent database spam and improve readability.
- **Interactive Logs UI**: A dark-themed in-app screen to search logs, filter by tag chips (Bluetooth, Geofence, API, Service), copy formatted logs to clipboard, and clear the database.

## 📄 License
This project is licensed under the [MIT License](https://opensource.org/licenses/MIT).
