"""GenVoucher old-defaults.txt: SHA-256 of every committed version of every default voucher yml (same normalisation as
Upgrade.hash: no \\r, trailing spaces stripped per line, trailing newlines removed). The current working copy is NOT
listed (it is the new default)."""
import hashlib
import os
import subprocess

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FILES = sorted('vouchers/' + n for n in os.listdir(os.path.join(REPO, 'src/main/resources/vouchers')) if n.endswith('.yml'))


def norm_hash(data: bytes) -> str:
    text = data.decode('utf-8').replace('\r', '')
    lines = [l.rstrip() for l in text.split('\n')]
    norm = '\n'.join(lines) + '\n'
    norm = norm.rstrip('\n')
    return hashlib.sha256(norm.encode('utf-8')).hexdigest()


def git(*args):
    return subprocess.run(['git', '-C', REPO, *args], capture_output=True, check=True).stdout


out = ['# Hash các bản mặc định cũ (mọi commit). File trên server trùng 1 dòng ở đây = chưa sửa tay, jar mới thay bằng bản mới.']
for f in FILES:
    path = 'src/main/resources/' + f
    current = norm_hash(open(os.path.join(REPO, path), 'rb').read())
    seen = []
    for c in git('log', '--format=%H', '--', path).decode().split():
        try:
            h = norm_hash(git('show', f'{c}:{path}'))
        except subprocess.CalledProcessError:
            continue
        if h != current and h not in seen:
            seen.append(h)
    out += [f'{f} {h}' for h in seen]
open(os.path.join(REPO, 'src/main/resources/old-defaults.txt'), 'w', encoding='utf-8', newline='\n').write('\n'.join(out) + '\n')
print(len(out) - 1, 'hashes')
