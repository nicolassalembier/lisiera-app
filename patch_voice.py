import re
import sys

# Dictee vocale (APK dev) : declare le micro et le service de reconnaissance vocale dans le manifeste.
# Reserve au workflow dev.yml : la prod (main.yml, play.yml) n'est pas touchee.
p = 'android/app/src/main/AndroidManifest.xml'
s = open(p, encoding='utf-8').read()
k = s.find('<application')
if k < 0:
    sys.exit('ERREUR patch_voice : balise <application> introuvable')
add = ''
if 'android.permission.RECORD_AUDIO' not in s:
    add += '    <uses-permission android:name="android.permission.RECORD_AUDIO" />\n'
if 'android.speech.RecognitionService' not in s:
    add += '    <queries>\n        <intent>\n            <action android:name="android.speech.RecognitionService" />\n        </intent>\n    </queries>\n'
if add:
    s = s[:k] + add + '    ' + s[k:]
    open(p, 'w', encoding='utf-8').write(s)
chk = open(p, encoding='utf-8').read()
if 'android.permission.RECORD_AUDIO' not in chk or 'android.speech.RecognitionService' not in chk:
    sys.exit('ERREUR patch_voice : controle final echoue')
if chk.count('<uses-permission android:name="android.permission.RECORD_AUDIO" />') != 1:
    sys.exit('ERREUR patch_voice : permission RECORD_AUDIO en double')
print('patch_voice OK :', len(add.splitlines()), 'ligne(s) ajoutee(s)')
