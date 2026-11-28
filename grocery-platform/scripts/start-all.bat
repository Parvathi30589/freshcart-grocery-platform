@echo off
REM Starts the whole platform on Windows, one console window per service.
REM Set your PostgreSQL password first (same window):   set DB_PASSWORD=yourpassword
cd /d "%~dp0\.."
call mvn -q clean install -DskipTests || exit /b 1

start "eureka-server" cmd /k "cd eureka-server && mvn spring-boot:run"
timeout /t 15 /nobreak >nul
start "config-server" cmd /k "cd config-server && mvn spring-boot:run"
timeout /t 12 /nobreak >nul
start "user-service" cmd /k "cd user-service && mvn spring-boot:run"
start "product-service" cmd /k "cd product-service && mvn spring-boot:run"
start "inventory-service" cmd /k "cd inventory-service && mvn spring-boot:run"
start "order-service" cmd /k "cd order-service && mvn spring-boot:run"
timeout /t 20 /nobreak >nul
start "api-gateway" cmd /k "cd api-gateway && mvn spring-boot:run"
echo Eureka: http://localhost:8761   UI: http://localhost:8080/index.html
