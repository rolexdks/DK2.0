# 2 दिसंबर 2026: स्टोरी राइटर - कस्टम मिनट / किरदार / रेफरेंस
go .StoryWriterActivity; shot ${tag}_x1_story_top 6
adb shell input swipe 540 1600 540 900 400; shot ${tag}_x2_story_form 2
{ tap "कस्टम" ; } ; shot ${tag}_x3_story_custom 2
adb shell input swipe 540 1600 540 700 400; shot ${tag}_x4_story_ref 2
# 2 दिसंबर 2026: स्टोरी - मॉडल चुनने वाली लिस्ट
go .StoryWriterActivity; sleep 3; { tap "मॉडल बदलें" || tap "Change model" || tap "change model" || adb shell input tap 400 230 ; } ; shot ${tag}_x5_story_model 6
