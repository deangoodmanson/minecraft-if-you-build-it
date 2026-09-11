package ifybi.mod.ui;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.Input;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.Action;
import net.minecraft.server.dialog.action.CommandTemplate;
import net.minecraft.server.dialog.action.ParsedTemplate;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.level.ServerPlayer;

/**
 * How this mod builds a dialog, and the place the three composition rules from
 * the M0 spike ([docs/m0/dialogs.md], repeated in [11 Interface]) are enforced
 * rather than remembered:
 *
 * <ol>
 *   <li>A dialog with an input gets <strong>one action plus cancel</strong>.
 *       {@link #withInput} throws otherwise, so the rule cannot be broken by a
 *       later edit; Geyser folds several buttons into a dropdown and the screen
 *       reads badly on Bedrock.</li>
 *   <li>Nothing load-bearing lives in a tooltip or an item body. There is no
 *       tooltip parameter on any builder here and no {@code ItemBody} helper:
 *       neither reaches Bedrock, so the mod does not use them at all.</li>
 *   <li>A slider's units and current reading are in the body text. The rent
 *       slider's body carries them; see {@link Screens#rent}.</li>
 * </ol>
 *
 * <p>Dialogs go out as inline (direct) holders on {@code ClientboundShowDialogPacket},
 * so no datapack ships with the mod and every screen is computed per player.
 */
public final class Dialogs {

	/** A button wide enough for a Plot name and a price. */
	public static final int WIDE = 310;

	/** The default action-button width. */
	public static final int NORMAL = 200;

	private Dialogs() {
	}

	// ---- bodies ----------------------------------------------------------

	public static DialogBody plain(String text) {
		return new PlainMessage(Component.literal(text), PlainMessage.DEFAULT_WIDTH);
	}

	public static DialogBody plain(Component text) {
		return new PlainMessage(text, PlainMessage.DEFAULT_WIDTH);
	}

	/** A greyed body line: a note, a placeholder, a "not yet" line. */
	public static DialogBody quiet(String text) {
		return plain(Component.literal(text).withStyle(ChatFormatting.GRAY));
	}

	/** A body line that reports a fault or a refusal. */
	public static DialogBody bad(String text) {
		return plain(Component.literal(text).withStyle(ChatFormatting.RED));
	}

	/**
	 * A body line at the yellow threshold: a Need in its warning band, a wage
	 * nobody will take. Colours follow [07]'s thresholds, and the level word is
	 * always in the text as well — Bedrock renders a sidebar in one colour and a
	 * dialog body in whatever Geyser's legacy mapping gives it.
	 */
	public static DialogBody warn(String text) {
		return plain(Component.literal(text).withStyle(ChatFormatting.YELLOW));
	}

	// ---- buttons ---------------------------------------------------------

	/** A button that runs a fixed command as the player who clicked it. */
	public static ActionButton button(String label, String command) {
		return button(label, command, NORMAL);
	}

	public static ActionButton button(String label, String command, int width) {
		return new ActionButton(
				new CommonButtonData(Component.literal(label), width),
				Optional.of(new StaticAction(new ClickEvent.RunCommand(command))));
	}

	/**
	 * A button whose command template substitutes the dialog's inputs, which is
	 * the only way a slider's value reaches the server from both platforms:
	 * {@code dynamic/custom} translates through Geyser but Fabric API exposes no
	 * event for the packet it arrives on (docs/m0/dialogs.md).
	 */
	public static ActionButton templateButton(String label, String template) {
		return new ActionButton(
				new CommonButtonData(Component.literal(label), NORMAL),
				Optional.of(commandTemplate(template)));
	}

	/** The exit button: closes, runs nothing. */
	public static ActionButton exit(String label) {
		return new ActionButton(
				new CommonButtonData(Component.literal(label), 150), Optional.empty());
	}

	// ---- whole dialogs ---------------------------------------------------

	/** A screen of body text and a column of buttons. No inputs. */
	public static Dialog screen(String title, String externalTitle,
			List<DialogBody> body, List<ActionButton> actions, ActionButton exit) {
		CommonDialogData common = new CommonDialogData(
				Component.literal(title),
				Optional.of(Component.literal(externalTitle)),
				true,
				false,
				DialogAction.CLOSE,
				List.copyOf(body),
				List.of());

		return new MultiActionDialog(common, List.copyOf(actions), Optional.of(exit), 1);
	}

	/**
	 * A screen with one input. Rule 1: exactly one action, plus the cancel.
	 *
	 * @throws IllegalArgumentException if a caller ever adds a second action
	 */
	public static Dialog withInput(String title, String externalTitle,
			List<DialogBody> body, Input input, ActionButton action, ActionButton cancel) {
		List<ActionButton> actions = List.of(action);

		if (actions.size() != 1) {
			throw new IllegalArgumentException(
					"a dialog with an input gets one action plus cancel (docs/m0/dialogs.md)");
		}

		CommonDialogData common = new CommonDialogData(
				Component.literal(title),
				Optional.of(Component.literal(externalTitle)),
				true,
				false,
				DialogAction.CLOSE,
				List.copyOf(body),
				List.of(input));

		return new MultiActionDialog(common, actions, Optional.of(cancel), 1);
	}

	/**
	 * The two-button confirmation every destructive action goes through, with
	 * the consequence named in the body ([11 Interface], "Confirmations").
	 */
	public static Dialog confirm(String title, List<DialogBody> body,
			String yesLabel, String yesCommand, String noLabel) {
		CommonDialogData common = new CommonDialogData(
				Component.literal(title),
				Optional.of(Component.literal(title)),
				true,
				false,
				DialogAction.CLOSE,
				List.copyOf(body),
				List.of());

		return new ConfirmationDialog(
				common,
				new ActionButton(
						new CommonButtonData(
								Component.literal(yesLabel).withStyle(ChatFormatting.RED), 150),
						Optional.of(new StaticAction(new ClickEvent.RunCommand(yesCommand)))),
				new ActionButton(
						new CommonButtonData(Component.literal(noLabel), 150),
						Optional.empty()));
	}

	// ---- sending ---------------------------------------------------------

	public static void open(ServerPlayer player, Dialog dialog) {
		player.openDialog(Holder.direct(dialog));
	}

	/** A mutable list to build a body into. */
	public static List<DialogBody> body() {
		return new ArrayList<>();
	}

	/**
	 * {@link ParsedTemplate} has no public constructor; its codec is the way in,
	 * so a template is parsed from the string form a datapack would use.
	 */
	private static Action commandTemplate(String template) {
		ParsedTemplate parsed = ParsedTemplate.CODEC
				.parse(JsonOps.INSTANCE, new JsonPrimitive(template))
				.getOrThrow(message -> new IllegalArgumentException(
						"bad command template '" + template + "': " + message));

		return new CommandTemplate(parsed);
	}
}
