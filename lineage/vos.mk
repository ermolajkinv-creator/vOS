# Inherit this from the target product after the LineageOS configuration.
PRODUCT_PACKAGES += vOSHome vOSStudio vOSShell vOSFramework vos-preferred-home DynamicSystemInstallationService
PRODUCT_PACKAGES := $(filter-out Updater AudioFX BasicDreams EasterEgg PhotoTable PartnerBookmarksProvider Traceur,$(PRODUCT_PACKAGES))
PRODUCT_PRODUCT_PROPERTIES += ro.product.vos.version=1.0 ro.product.vos.platform=24.0
TARGET_BOOTANIMATION := vendor/vos/art/bootanimation.zip
TARGET_BOOTANIMATION_DARK := vendor/vos/art/bootanimation.zip
