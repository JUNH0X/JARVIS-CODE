import sys

title, path, limit = sys.argv[1], sys.argv[2], int(sys.argv[3])
try:
    data = open(path, errors='replace').read()
except Exception as e:
    data = '(cannot read %s: %s)' % (path, e)
if not data.strip():
    data = '(empty)'
data = data[:limit]
data = data.replace('%', '%25').replace('\r', '').replace('\n', '%0A')
print('::notice title=%s::%s' % (title, data))
