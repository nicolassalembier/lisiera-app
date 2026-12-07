import os
import shutil
import sys

# Notifications ET lecture a voix haute du fil de battue quand l'application n'est pas affichee (Android).
# Les fichiers Java du depot utilises par l'AAB (GuideVoice, LisieraTrackerService...) ne sont PAS modifies :
# on travaille sur la copie du projet Android genere (comme patch_walker.py), donc l'AAB du test ferme n'est pas concerne.

d = 'android/app/src/main/java/fr/lisiera/app'
for f in ('LisieraFeedNotifier.java', 'LisieraFeedPlugin.java'):
    if not os.path.exists(f):
        sys.exit('ERREUR patch_feed : fichier manquant ' + f)
    shutil.copy(f, os.path.join(d, f))

# 1. le service appelle le notificateur apres chaque reponse du serveur (avec la derniere position connue, pour « a 100 metres au nord-est »)
ADD = ('private final LisieraFeedNotifier feedN = new LisieraFeedNotifier(this);\n'
       '    private void feedNotify(JSONObject jr) {\n'
       '        try {\n'
       '            feedN.onPing(jr, url, code, token, appVisible, last);\n'
       '        } catch (Throwable t) {\n'
       '            // sans importance : la position continue d\'etre envoyee\n'
       '        }\n'
       '    }\n'
       '    ')
svc = os.path.join(d, 'LisieraTrackerService.java')
s = open(svc, encoding='utf-8').read()
if 'feedNotify(' not in s:
    a = 'handleWalkers(jr);'
    b = 'private void sendOnce() throws Exception {'
    for x in (a, b):
        if s.count(x) != 1:
            sys.exit('ERREUR patch_feed : « %s » trouve %d fois dans LisieraTrackerService.java (attendu 1)' % (x, s.count(x)))
    s = s.replace(a, a + ' feedNotify(jr);')
    s = s.replace(b, ADD + b)
    open(svc, 'w', encoding='utf-8').write(s)

# 2. la voix du guidage (GuideVoice) recoit une lecture « a la suite » : un message du fil ne coupe pas le guidage en cours
gv = os.path.join(d, 'GuideVoice.java')
if not os.path.exists(gv):
    sys.exit('ERREUR patch_feed : GuideVoice.java absent du projet genere (patch_android.py doit etre lance avant)')
g = open(gv, encoding='utf-8').read()
if 'speakAdd(' not in g:
    anchor = 'static synchronized void stop() {'
    if g.count(anchor) != 1:
        sys.exit('ERREUR patch_feed : « %s » trouve %d fois dans GuideVoice.java (attendu 1)' % (anchor, g.count(anchor)))
    NEW = ('/** lecture a la suite (annonces du fil) : le message est dit apres celui en cours, sans le couper */\n'
           '    static synchronized void speakAdd(Context ctx, String text) {\n'
           '        if (text == null || text.length() == 0) return;\n'
           '        app = ctx.getApplicationContext();\n'
           '        if (tts == null) {\n'
           '            speak(ctx, text);\n'
           '            return;\n'
           '        }\n'
           '        if (!ready) {\n'
           '            pending = (pending == null || pending.length() == 0) ? text : pending + " " + text;\n'
           '            return;\n'
           '        }\n'
           '        focus();\n'
           '        try {\n'
           '            tts.speak(text, TextToSpeech.QUEUE_ADD, null, "f" + (++seq));\n'
           '        } catch (Exception e) {\n'
           '            // ignore\n'
           '        }\n'
           '    }\n'
           '    ')
    i = g.index(anchor)
    ls = g.rfind('\n', 0, i) + 1
    indent = g[ls:i]
    if indent.strip() != '':
        sys.exit('ERREUR patch_feed : ancre inattendue dans GuideVoice.java')
    g = g[:i] + NEW + g[i:]
    open(gv, 'w', encoding='utf-8').write(g)

# 3. le plugin est enregistre dans MainActivity
ma = os.path.join(d, 'MainActivity.java')
t = open(ma, encoding='utf-8').read()
if 'LisieraFeedPlugin' not in t:
    old = 'registerPlugin(LisieraTrackerPlugin.class);'
    if t.count(old) != 1:
        sys.exit('ERREUR patch_feed : registerPlugin(LisieraTrackerPlugin) trouve %d fois (attendu 1)' % t.count(old))
    t = t.replace(old, old + '\n        registerPlugin(LisieraFeedPlugin.class);')
    open(ma, 'w', encoding='utf-8').write(t)

# 4. controle
if ('feedNotify(jr);' not in open(svc, encoding='utf-8').read()
        or 'LisieraFeedPlugin' not in open(ma, encoding='utf-8').read()
        or 'speakAdd(' not in open(gv, encoding='utf-8').read()
        or 'feedN.onPing(jr, url, code, token, appVisible, last);' not in open(svc, encoding='utf-8').read()):
    sys.exit('ERREUR patch_feed : controle final echoue')
print('patch_feed OK')
