@echo off
setlocal
chcp 65001 >nul
title EFPI 4-Way Quality Viewer (127.0.0.1:8765)

set "HOST=127.0.0.1"
set "PORT=8765"
set "VIEWER_DIR=%~dp0..\..\.efpi-local\quality-4way"
set "URL=http://%HOST%:%PORT%/viewer.html"

echo ========================================================
echo  EFPI 4-Way Quality Viewer ローカル閲覧サーバー
echo ========================================================
echo.

rem 1. Python 3 確認 (py -3 を優先、なければ python)
set "PY_CMD="
where py >nul 2>&1
if not errorlevel 1 (
    py -3 --version >nul 2>&1
    if not errorlevel 1 set "PY_CMD=py -3"
)
if not defined PY_CMD (
    where python >nul 2>&1
    if not errorlevel 1 (
        python --version >nul 2>&1
        if not errorlevel 1 set "PY_CMD=python"
    )
)
if not defined PY_CMD (
    echo [ERROR] Python 3 が見つかりませんでした。
    echo Python 3 をインストールし、PATH または Python Launcher ^(py^) を有効にしてください。
    echo.
    if not defined EFPI_NO_PAUSE pause
    exit /b 1
)

rem 2. 再生データ存在確認
if not exist "%VIEWER_DIR%\viewer.html" (
    echo [ERROR] viewer.html が見つかりません:
    echo   %VIEWER_DIR%\viewer.html
    echo.
    echo 先に以下のコマンドで 4 方式データを生成してください:
    echo   %PY_CMD% tools\quality\build_viewer.py ".efpi-local\<captureRun>\capture" ".efpi-local\quality-4way" --scale root
    echo.
    if not defined EFPI_NO_PAUSE pause
    exit /b 2
)
if not exist "%VIEWER_DIR%\manifest.json" (
    echo [ERROR] manifest.json が見つかりません:
    echo   %VIEWER_DIR%\manifest.json
    echo.
    echo 先に以下のコマンドで 4 方式データを生成してください:
    echo   %PY_CMD% tools\quality\build_viewer.py ".efpi-local\<captureRun>\capture" ".efpi-local\quality-4way" --scale root
    echo.
    if not defined EFPI_NO_PAUSE pause
    exit /b 2
)

rem 3. ポート競合確認
%PY_CMD% -c "import socket; s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 0); s.bind(('%HOST%', %PORT%)); s.close()" >nul 2>&1
if errorlevel 1 (
    echo [ERROR] ポート %HOST%:%PORT% は既に使用されています。
    echo 他のサーバーや既存のビューワーウィンドウを終了してから、もう一度実行してください。
    echo.
    if not defined EFPI_NO_PAUSE pause
    exit /b 3
)

echo 配信フォルダ: %VIEWER_DIR%
echo アクセス URL: %URL%
echo.
echo 既定のブラウザを開きます...
echo サーバーを停止するには、このウィンドウで Ctrl+C を押してください。
echo.

rem サーバー起動直後に既定ブラウザを開く (本体はフォアグラウンドで Ctrl+C 停止可能)
start "" /b %PY_CMD% -c "import time, webbrowser; time.sleep(0.8); webbrowser.open('%URL%')"

%PY_CMD% -m http.server %PORT% --bind %HOST% --directory "%VIEWER_DIR%"
set "RC=%ERRORLEVEL%"

echo.
if not "%RC%"=="0" (
    echo [INFO] サーバーが終了しました ^(終了コード: %RC%^)。
    if not defined EFPI_NO_PAUSE pause
)
exit /b %RC%
