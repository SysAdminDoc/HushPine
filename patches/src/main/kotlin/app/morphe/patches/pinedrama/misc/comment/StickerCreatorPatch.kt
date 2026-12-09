/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.pinedrama.misc.comment

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patches.pinedrama.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.pinedrama.misc.extension.sharedExtensionPatch
import app.morphe.patches.pinedrama.misc.settings.registerForBuildDetails
import app.morphe.util.addInstructions
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal const val STICKER_CREATOR = "Lapp/morphe/extension/pinedrama/comment/StickerCreator;"
/** The basic sticker panel's Saved page. Since 48.0.4 it ships only in the df_im_bootfinish module. */
internal const val FAVOURITE_STICKER_PAGE = "Lcom/ss/android/ugc/aweme/im/sticker/basic/panel/BasicFavouriteStickerPageCell;"
internal const val COMMENT_KEYBOARD_PANELS =
    "Lcom/ss/android/ugc/aweme/comment/keyboard/keyboardv2/refactor/CommentKeyboardMultiPanelAssem;"
private const val STICKER_STORE_HELPER = "Lcom/ss/android/ugc/aweme/util/IStickerStoreHelper;"
private const val PHOTO_TO_STICKER_RESPONSE = "Lcom/ss/android/ugc/aweme/comment/easteregg/model/PhotoToStickerResponse;"
private const val IM_STICKER_API = "Lcom/ss/android/ugc/aweme/im/sticker/api/IMStickerApi;"
private const val STICKER_ITEM = "Lcom/ss/android/ugc/aweme/im/common/model/StickerItem;"
private const val STICKER_UPLOAD_CONFIG_API = "Lcom/ss/android/ugc/aweme/subscription/pgc/jsbridge/upload/StickerUploadConfigApi;"
private const val STICKER_ACCOUNT_SERVICE = "Lcom/ss/android/ugc/aweme/IAccountService;"
private const val STICKER_OBJECT = "Ljava/lang/Object;"
private const val STICKER_STRING = "Ljava/lang/String;"
/** What the keyboard logs as it starts opening a panel, just before it mounts the sticker panel. */
internal const val PANEL_OPEN_LOG = "startPanelOpen at "

private fun MethodReference.stickerDescriptor() =
    "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

private fun FieldReference.stickerDescriptor() = "$definingClass->$name:$type"

private fun Method.stickerMethodCalls(): List<MethodReference> =
    implementation?.instructions?.mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference } ?: emptyList()

private val Instruction.methodReference get() = (this as? ReferenceInstruction)?.reference as? MethodReference

/**
 * The comment keyboard opening its sticker panel (WC on PineDrama 48.0.4). It asks for the sticker
 * store helper, mounts the panel into its slot, then shows the slot.
 */
internal object CommentStickerPanelFingerprint : Fingerprint(
    definingClass = COMMENT_KEYBOARD_PANELS,
    returnType = "V",
    strings = listOf(PANEL_OPEN_LOG),
    custom = { method, _ ->
        method.implementation?.instructions?.any {
            ((it as? ReferenceInstruction)?.reference as? TypeReference)?.type == STICKER_STORE_HELPER
        } == true
    },
)

/**
 * The suspend fun asking im/upload_config for an ImageX token, the only caller of
 * StickerUploadConfigApi.getUploadConfig (04AH.LIZ on PineDrama 48.0.4).
 */
internal object StickerUploadConfigFingerprint : Fingerprint(
    returnType = STICKER_OBJECT,
    parameters = listOf("L"),
    custom = { method, _ ->
        AccessFlags.STATIC.isSet(method.accessFlags) &&
            method.stickerMethodCalls().any { it.definingClass == STICKER_UPLOAD_CONFIG_API && it.name == "getUploadConfig" }
    },
)

/**
 * The server parameter the comment image uploader hands ImageX (04AI.LIZ on PineDrama 48.0.4). A
 * sibling builds the same string from a cached account holder, so the store region read through
 * IAccountService is what tells them apart.
 */
internal object StickerServerParameterFingerprint : Fingerprint(
    returnType = STICKER_STRING,
    parameters = listOf(),
    strings = listOf("&StoreRegion="),
    custom = { method, _ ->
        AccessFlags.STATIC.isSet(method.accessFlags) &&
            method.stickerMethodCalls().any { it.definingClass == STICKER_ACCOUNT_SERVICE && it.name == "getStoreRegionUpperCase" }
    },
)

/**
 * The comment photo-to-sticker's finish (0W48.invokeSuspend on PineDrama 48.0.4): it takes the
 * sticker the server made from a comment's photo and adds it to Saved through the sticker store.
 * The add-to-Saved bridge comes out of it.
 */
internal object StickerAddToSavedFingerprint : Fingerprint(
    returnType = STICKER_OBJECT,
    parameters = listOf(STICKER_OBJECT),
    custom = { method, _ ->
        method.name == "invokeSuspend" &&
            method.implementation?.instructions?.any {
                val field = (it as? ReferenceInstruction)?.reference as? FieldReference
                field?.definingClass == PHOTO_TO_STICKER_RESPONSE && field.type == STICKER_ITEM
            } == true &&
            method.stickerMethodCalls().any { it.definingClass == IM_STICKER_API && it.name == "getImStickerStoreService" }
    },
)

/** One call PineDrama makes, with the invoke it makes it with. */
internal data class StickerCall(val invoke: String, val reference: MethodReference)

internal class StickerCreatorCalls(
    val uploadConfig: MethodReference,
    val serverParameter: MethodReference,
    val storeHolder: FieldReference,
    val storeApi: StickerCall,
    val storeService: StickerCall,
    val addToStore: StickerCall,
) {
    val continuation: String get() = uploadConfig.parameterTypes.single().toString()
}

private fun Opcode.stickerInvoke(): String? = when (this) {
    Opcode.INVOKE_STATIC, Opcode.INVOKE_STATIC_RANGE -> "invoke-static"
    Opcode.INVOKE_VIRTUAL, Opcode.INVOKE_VIRTUAL_RANGE -> "invoke-virtual"
    Opcode.INVOKE_INTERFACE, Opcode.INVOKE_INTERFACE_RANGE -> "invoke-interface"
    else -> null
}

/** The one call in [method] that [wanted] takes, with its invoke. */
private fun stickerCall(method: Method, where: String, what: String, wanted: (MethodReference) -> Boolean): StickerCall {
    val found = method.implementation?.instructions?.mapNotNull { instruction ->
        val reference = instruction.methodReference
        val invoke = instruction.opcode.stickerInvoke()
        if (reference != null && invoke != null && wanted(reference)) StickerCall(invoke, reference) else null
    }?.distinct() ?: emptyList()
    if (found.size != 1) throw PatchException("Create stickers: ${found.size} $what calls in $where, expected 1")
    return found.single()
}

/** Reads every call the bridges need: the upload's two, and the add to Saved from the photo-to-sticker. */
internal fun stickerCreatorCalls(uploadConfig: Method, serverParameter: Method, addToSaved: Method): StickerCreatorCalls {
    val where = "the photo-to-sticker"
    val storeService = stickerCall(addToSaved, where, "sticker store") {
        it.definingClass == IM_STICKER_API && it.name == "getImStickerStoreService" && it.parameterTypes.isEmpty()
    }
    val storeApi = stickerCall(addToSaved, where, "IMStickerApi getter") {
        it.returnType == IM_STICKER_API && it.parameterTypes.isEmpty() && it.definingClass != IM_STICKER_API
    }
    val addToStore = stickerCall(addToSaved, where, "add to Saved") {
        it.definingClass == storeService.reference.returnType && it.returnType == "V" &&
            it.parameterTypes.map { type -> type.toString() } == listOf(STICKER_ITEM)
    }
    val holders = addToSaved.implementation!!.instructions.filter { it.opcode == Opcode.SGET_OBJECT }
        .mapNotNull { (it as ReferenceInstruction).reference as? FieldReference }
        .filter { it.definingClass == IM_STICKER_API && it.type == storeApi.reference.definingClass }
        .distinct()
    if (holders.size != 1) throw PatchException("Create stickers: ${holders.size} IMStickerApi holders in $where, expected 1")
    for (call in listOf(storeApi, storeService, addToStore)) {
        if (call.invoke == "invoke-static") throw PatchException("Create stickers: ${call.reference.name} is called static")
    }
    if (uploadConfig.parameterTypes.size != 1) throw PatchException("Create stickers: the upload config takes ${uploadConfig.parameterTypes.size} arguments")
    return StickerCreatorCalls(uploadConfig, serverParameter, holders.single(), storeApi, storeService, addToStore)
}

private fun stickerBridge(name: String, parameters: List<String>, returnType: String, locals: Int, accessFlags: Int, smali: String) =
    MutableMethod(
        ImmutableMethod(
            STICKER_CREATOR, name, parameters.map { ImmutableMethodParameter(it, null, null) }, returnType, accessFlags,
            null, null, ImmutableMethodImplementation(locals + parameters.size, emptyList(), null, null),
        ),
    ).apply { addInstructions(0, smali) }

/** The bridge bodies StickerCreator's stubs get, by name. Each passes its arguments straight on. */
internal fun stickerCreatorBridges(
    calls: StickerCreatorCalls,
    flagsFor: (String) -> Int = { AccessFlags.STATIC.value },
): List<MutableMethod> {
    val continuation = calls.continuation
    return listOf(
        stickerBridge(
            "uploadConfig", listOf(STICKER_OBJECT), STICKER_OBJECT, 1, flagsFor("uploadConfig"),
            """
                check-cast p0, $continuation
                invoke-static { p0 }, ${calls.uploadConfig.stickerDescriptor()}
                move-result-object v0
                return-object v0
            """,
        ),
        stickerBridge(
            "uploadServerParameter", listOf(), STICKER_STRING, 1, flagsFor("uploadServerParameter"),
            """
                invoke-static { }, ${calls.serverParameter.stickerDescriptor()}
                move-result-object v0
                return-object v0
            """,
        ),
        stickerBridge(
            "addToSaved", listOf(STICKER_OBJECT), "V", 1, flagsFor("addToSaved"),
            """
                sget-object v0, ${calls.storeHolder.stickerDescriptor()}
                ${calls.storeApi.invoke} { v0 }, ${calls.storeApi.reference.stickerDescriptor()}
                move-result-object v0
                ${calls.storeService.invoke} { v0 }, ${calls.storeService.reference.stickerDescriptor()}
                move-result-object v0
                check-cast p0, $STICKER_ITEM
                ${calls.addToStore.invoke} { v0, p0 }, ${calls.addToStore.reference.stickerDescriptor()}
                return-void
            """,
        ),
        stickerBridge(
            "continuationType", listOf(), "Ljava/lang/Class;", 1, flagsFor("continuationType"),
            """
                const-class v0, $continuation
                return-object v0
            """,
        ),
    )
}

/**
 * Puts the bridges [bridges] builds in place of StickerCreator's stubs. Each bridge keeps its stub's
 * flags: R8 makes the Java package-private stubs public, and the extension's callers were built
 * against that.
 */
internal fun MutableClass.swapStickerStubs(bridges: ((String) -> Int) -> List<MutableMethod>) {
    val stubs = bridges { AccessFlags.STATIC.value }.associate { shape ->
        val stub = methods.singleOrNull {
            it.name == shape.name && it.returnType == shape.returnType &&
                it.parameterTypes.map { type -> type.toString() } == shape.parameterTypes.map { type -> type.toString() }
        } ?: throw PatchException("Create stickers: StickerCreator has no ${shape.name} stub")
        if (!AccessFlags.STATIC.isSet(stub.accessFlags)) {
            throw PatchException("Create stickers: the ${shape.name} stub isn't static")
        }
        shape.name to stub
    }
    for (bridge in bridges { name -> stubs.getValue(name).accessFlags }) {
        methods.remove(stubs.getValue(bridge.name))
        methods.add(bridge)
    }
}

/** The upload and add-to-Saved bridges in place of their stubs. */
internal fun MutableClass.swapStickerStubs(calls: StickerCreatorCalls) =
    swapStickerStubs { flags -> stickerCreatorBridges(calls, flags) }

/** Whether [instruction] is the static call that sets a view's visibility: (I, View)V. */
private fun isVisibilityCall(instruction: Instruction): Boolean {
    val reference = instruction.methodReference ?: return false
    return instruction.opcode == Opcode.INVOKE_STATIC && reference.returnType == "V" &&
        reference.parameterTypes.map { it.toString() } == listOf("I", "Landroid/view/View;")
}

/** Whether [instruction] mounts an assem into a UI assem: (UIAssem, Function1)V. */
private fun isMountCall(instruction: Instruction): Boolean {
    val reference = instruction.methodReference ?: return false
    return reference.returnType == "V" && reference.parameterTypes.map { it.toString() } ==
        listOf("Lcom/bytedance/assem/arch/core/UIAssem;", "Lkotlin/jvm/functions/Function1;")
}

/**
 * Hands the sticker slot to StickerCreator right after the keyboard shows it: the first visibility
 * call after the panel open log and the sticker panel's mount. The keyboard's fallback with no
 * sticker panel shows the same slot, and StickerCreator finds no Saved page in it.
 */
internal fun MutableMethod.addStickerPanelHook() {
    val code = implementation?.instructions?.toList()
        ?: throw PatchException("Create stickers: the sticker panel opener has no code")
    val opened = code.indexOfFirst { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == PANEL_OPEN_LOG }
    if (opened < 0) throw PatchException("Create stickers: the sticker panel opener doesn't log its open")
    val mounted = (opened until code.size).firstOrNull { isMountCall(code[it]) }
        ?: throw PatchException("Create stickers: the sticker panel opener mounts no panel")
    val shown = (mounted until code.size).firstOrNull { isVisibilityCall(code[it]) }
        ?: throw PatchException("Create stickers: the sticker panel opener never shows the slot")
    val slot = (code[shown] as FiveRegisterInstruction).registerD
    addInstructions(
        shown + 1,
        "invoke-static/range { v$slot .. v$slot }, $STICKER_CREATOR->onStickerPanel(Landroid/view/View;)V",
    )
}

@Suppress("unused")
val createStickersPatch = bytecodePatch(
    name = "Create stickers",
    description = "Adds a Create button to the Saved page of the comment sticker panel once PineDrama can " +
        "save a new sticker. PineDrama 48.0.4 dropped the call that saves one, so for now the button " +
        "stays hidden instead of showing up and doing nothing.",
    default = true,
) {
    category("Comments")
    dependsOn(sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.pineDrama())

    execute {
        // The keyboard, the uploader and the add to Saved are all in the base APK, so each anchor
        // is hard. The sticker panel itself comes from a feature module, which StickerCreator
        // looks for at run time.
        val calls = stickerCreatorCalls(
            StickerUploadConfigFingerprint.originalMethod,
            StickerServerParameterFingerprint.originalMethod,
            StickerAddToSavedFingerprint.originalMethod,
        )
        mutableClassDefBy(STICKER_CREATOR).swapStickerStubs(calls)
        CommentStickerPanelFingerprint.method.addStickerPanelHook()
        registerForBuildDetails("enableStickerCreator")
    }
}
