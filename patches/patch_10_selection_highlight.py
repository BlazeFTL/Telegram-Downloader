import os
import sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from _common import *

TAG = "p10-selection-highlight"
if already(TAG):
    print("skip " + TAG)
    sys.exit(0)

write_new(RES + "/drawable/zx_item_selected.xml", '''<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="?attr/colorPrimaryContainer" />
    <corners android:radius="8dp" />
</shape>
''')

for rel, bg in (
    ("/adapter/FileAdapter.kt", "item_background"),
    ("/adapter/ArchiveItemAdapter.kt", "item_background"),
    ("/adapter/FilePickerAdapter.kt", "item_background_3"),
):
    d = Doc(JAVA + rel)
    d.sub(
        "            binding.linearLayout.background = AppCompatResources.getDrawable(context, R.drawable.%s)\n"
        "            binding.linearLayout.backgroundTintList = ColorStateList.valueOf(color)\n" % bg,
        "            binding.linearLayout.background = AppCompatResources.getDrawable(context, R.drawable.zx_item_selected)\n"
        "            binding.linearLayout.backgroundTintList = null\n",
        label="selected background " + rel,
    )
    d.save()

mark(TAG)
print("ok " + TAG)
