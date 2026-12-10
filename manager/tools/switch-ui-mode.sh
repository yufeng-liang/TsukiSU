#!/system/bin/sh
for f in /data/data/com.yufeng.tsukisu/shared_prefs/*.xml; do
  sed -i 's/name="ui_mode">material/name="ui_mode">miuix/' "$f"
done
grep -ho 'name="ui_mode">[a-z]*' /data/data/com.yufeng.tsukisu/shared_prefs/*.xml