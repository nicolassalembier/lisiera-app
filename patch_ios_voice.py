import json
import os
import plistlib
import shutil
import sys

# Voix native iPhone (lecture a voix haute ecran verrouille).
#   python3 patch_ios_voice.py package   : cree le mini-plugin Capacitor local « lisiera-voice » (a installer avant « npx cap add ios »)
#   python3 patch_ios_voice.py native    : ajoute le mode d'arriere-plan « audio » dans Info.plist (apres « npx cap add ios »)
mode = sys.argv[1] if len(sys.argv) > 1 else ''

if mode == 'package':
    src = 'LisieraVoicePlugin.swift'
    if not os.path.exists(src):
        sys.exit('ERREUR patch_ios_voice : fichier manquant ' + src)
    root = 'lisiera-voice'
    d = os.path.join(root, 'ios', 'Sources', 'LisieraVoicePlugin')
    os.makedirs(d, exist_ok=True)
    shutil.copy(src, os.path.join(d, src))
    pkg = {
        'name': 'lisiera-voice',
        'version': '1.0.0',
        'description': 'Voix native iOS de Lisiera',
        'main': 'index.js',
        'files': ['ios/Sources', 'Package.swift', 'index.js'],
        'capacitor': {'ios': {'src': 'ios'}},
        'peerDependencies': {'@capacitor/core': '>=8.0.0'},
    }
    open(os.path.join(root, 'package.json'), 'w', encoding='utf-8').write(json.dumps(pkg, indent=2) + '\n')
    open(os.path.join(root, 'index.js'), 'w', encoding='utf-8').write('module.exports = {};\n')
    swift = '''// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "LisieraVoice",
    platforms: [.iOS(.v15)],
    products: [
        .library(name: "LisieraVoice", targets: ["LisieraVoicePlugin"])
    ],
    dependencies: [
        .package(url: "https://github.com/ionic-team/capacitor-swift-pm.git", from: "8.0.0")
    ],
    targets: [
        .target(
            name: "LisieraVoicePlugin",
            dependencies: [
                .product(name: "Capacitor", package: "capacitor-swift-pm"),
                .product(name: "Cordova", package: "capacitor-swift-pm")
            ],
            path: "ios/Sources/LisieraVoicePlugin")
    ]
)
'''
    open(os.path.join(root, 'Package.swift'), 'w', encoding='utf-8').write(swift)
    print('patch_ios_voice package OK')
elif mode == 'native':
    p = 'ios/App/App/Info.plist'
    if not os.path.exists(p):
        sys.exit('ERREUR patch_ios_voice native : Info.plist introuvable')
    with open(p, 'rb') as f:
        d = plistlib.load(f)
    modes = list(d.get('UIBackgroundModes', []))
    for m in ('location', 'audio'):
        if m not in modes:
            modes.append(m)
    d['UIBackgroundModes'] = modes
    with open(p, 'wb') as f:
        plistlib.dump(d, f)
    after = plistlib.load(open(p, 'rb')).get('UIBackgroundModes', [])
    if 'audio' not in after or 'location' not in after:
        sys.exit('ERREUR patch_ios_voice native : controle final echoue')
    print('patch_ios_voice native OK : ' + ', '.join(after))
else:
    sys.exit('usage : patch_ios_voice.py package | native')
