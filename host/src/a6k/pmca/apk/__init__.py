from asn1crypto.cms import ContentInfo
from zipfile import ZipFile

from . import axml

class ApkParser:
 def __init__(self, file):
  self._file = ZipFile(file)
  self._elements = axml.parse(self._file.read('AndroidManifest.xml'))

 def _attrs(self, tag):
  for name, attrs in self._elements:
   if name == tag:
    return attrs
  return {}

 def getPackageName(self):
  return self._attrs('manifest')['package']

 def getVersionCode(self):
  return int(self._attrs('manifest')['versionCode'])

 def getVersionName(self):
  return str(self._attrs('manifest')['versionName'])

 def getMinSdkVersion(self):
  return int(self._attrs('uses-sdk')['minSdkVersion'])

 def _getCerts(self):
  for info in self._file.infolist():
   if info.filename.startswith('META-INF/') and info.filename.endswith('.RSA'):
    for cert in ContentInfo.load(self._file.read(info))['content']['certificates']:
     yield cert.dump()

 def getCert(self):
  certs = list(self._getCerts())
  if len(certs) != 1:
   raise Exception('Cannot read certificate')
  return certs[0]
