set -e
read -p "الصق التوكن واضغط Enter: " TOKEN < /dev/tty
TOKEN=$(echo "$TOKEN" | tr -d '[:space:]')
GH_USER=$(curl -s -H "Authorization: token $TOKEN" https://api.github.com/user | grep -m1 '"login":' | sed -E 's/.*"login": *"([^"]+)".*/\1/')
[ -z "$GH_USER" ] && echo "❌ التوكن غير صالح!" && exit 1

cd ~/MacroSleep
git add .
git commit -m "Release v7.0 Material Design 3 Complete Redesign" || true
LOCAL_SHA=$(git rev-parse HEAD)
git remote set-url origin "https://${GH_USER}:${TOKEN}@github.com/${GH_USER}/MacroSleep.git"
git push -u origin main --force
git remote set-url origin "https://github.com/${GH_USER}/MacroSleep.git"

echo "🚀 جاري بناء v7.0 على GitHub (قد يستغرق دقيقتين لأول تحميل لـ Material 3)..."
while true; do
  sleep 10
  RUN_INFO=$(curl -s -H "Authorization: token $TOKEN" "https://api.github.com/repos/${GH_USER}/MacroSleep/actions/runs?per_page=1")
  if echo "$RUN_INFO" | grep -q "$LOCAL_SHA"; then
    STATUS=$(echo "$RUN_INFO" | grep -m1 '"status":' | sed -E 's/.*"status": *"([^"]+)".*/\1/')
    CONCLUSION=$(echo "$RUN_INFO" | grep -m1 '"conclusion":' | sed -E 's/.*"conclusion": *"?([^",}]+)"?.*/\1/')
    echo "⏳ الحالة: $STATUS"
    [ "$STATUS" = "completed" ] && break
  else
    echo "⏳ في انتظار بدء البناء..."
  fi
done

if [ "$CONCLUSION" != "success" ]; then
  echo "❌ فشل البناء ($CONCLUSION)! افتح Actions في GitHub ودزلي نص الخطأ."
  exit 1
fi

ARTIFACTS_URL=$(echo "$RUN_INFO" | grep -m1 '"artifacts_url":' | sed -E 's/.*"artifacts_url": *"([^"]+)".*/\1/')
ARTIFACT_URL=$(curl -s -H "Authorization: token $TOKEN" "$ARTIFACTS_URL" | grep -m1 '"archive_download_url":' | sed -E 's/.*"archive_download_url": *"([^"]+)".*/\1/')
ZIP_URL=$(curl -s -o /dev/null -w "%{redirect_url}" -H "Authorization: token $TOKEN" "$ARTIFACT_URL")
curl -fL --progress-bar -o ~/MacroSleep_v7_0.zip "${ZIP_URL:-$ARTIFACT_URL}"

mkdir -p ~/apk_out
rm -rf ~/apk_out/*
unzip -o ~/MacroSleep_v7_0.zip -d ~/apk_out
mv ~/apk_out/app-debug.apk ~/apk_out/MacroSleep_v7_0.apk
cp -f ~/apk_out/MacroSleep_v7_0.apk /sdcard/Download/MacroSleep_v7_0.apk

command -v python3 >/dev/null 2>&1 || pkg install -y python
pkill -f "http.server" >/dev/null 2>&1 || true
echo ""
echo "🎉 اكتمل v7.0 بنجاح! افتح كروم وادخل هذا الرابط:"
echo "http://127.0.0.1:8080/MacroSleep_v7_0.apk"
python3 -m http.server 8080 -d ~/apk_out
