import json, os, urllib.request, urllib.error
from google.oauth2 import service_account
import google.auth.transport.requests

sa_path = os.environ["GOOGLE_APPLICATION_CREDENTIALS"]
info = json.load(open(sa_path))
pid = info["project_id"]
creds = service_account.Credentials.from_service_account_file(
    sa_path, scopes=["https://www.googleapis.com/auth/cloud-platform"])
creds.refresh(google.auth.transport.requests.Request())
tok = creds.token
src = open("firestore.rules", encoding="utf-8").read()
base = "https://firebaserules.googleapis.com/v1"
rel = "projects/%s/releases/cloud.firestore" % pid

def api(method, url, body=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method, headers={
        "Authorization": "Bearer " + tok, "Content-Type": "application/json"})
    with urllib.request.urlopen(req) as r:
        return json.load(r)

rs = api("POST", "%s/projects/%s/rulesets" % (base, pid),
         {"source": {"files": [{"name": "firestore.rules", "content": src}]}})
ruleset = rs["name"]
print("ruleset:", ruleset)
try:
    api("POST", "%s/projects/%s/releases" % (base, pid),
        {"name": rel, "rulesetName": ruleset})
    print("release created")
except urllib.error.HTTPError as e:
    if e.code == 409:
        api("PATCH", "%s/%s?updateMask=rulesetName" % (base, rel),
            {"release": {"name": rel, "rulesetName": ruleset}})
        print("release updated")
    else:
        print("release error body:", e.read().decode(errors="ignore"))
        raise
print("firestore.rules published to", pid)
