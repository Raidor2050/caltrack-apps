# On-device food recognition model

`food-v1.tflite` is Google's AIY Vision food classifier V1 (`aiy/vision/classifier/food_V1`), a MobileNet V1
image classifier for 2,023 dishes, published by Google under the Apache License 2.0. Its English labels are
embedded in the file's metadata.

The apps download it once from this site the first time someone uses photo recognition, and check it against
SHA-256 `03dd6d9129501f97be00775d9e17b5d9ad13be730149352adb8f4ca953b7a650` (21,151,551 bytes) before using it.
The calorie and portion values for each dish are in `app/src/main/assets/food_labels.tsv`; they are estimates
for a typical recipe.
