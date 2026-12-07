package io.github.hiroaaaa.ballsports.fabric;

import io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.minecraft.client.util.ModelIdentifier;
import net.minecraft.util.Identifier;

/**
 * 把球拍的物品模型替换为代码生成的自定义 3D 模型（{@link PaddleBakedModel}）。
 *
 * <h2>做法</h2>
 * 用 Fabric 的 {@code ModelLoadingPlugin} + {@code modifyModelAfterBake}：
 * 资源重载烘焙完成后，如果这个模型正是球拍（{@code ballsports:pingpong_paddle#inventory}
 * 或 {@code ballsports:custom_pingpong_paddle#inventory}），
 * 就把烘焙结果包一层自定义的 3D 几何，其余设置（display 变换、粒子贴图、
 * 环境光、覆盖表）全部透传原模型。
 */
public final class PaddleModelPlugin implements ModelLoadingPlugin {

	/** 物品烘焙时的 ModelIdentifier 带有 #inventory 变体（普通 Identifier("ballsports", "item/pingpong_paddle") 不会命中） */
	private static final ModelIdentifier PADDLE_MODEL =
			new ModelIdentifier(new Identifier("ballsports", "pingpong_paddle"), "inventory");
	private static final ModelIdentifier CUSTOM_PADDLE_MODEL =
			new ModelIdentifier(new Identifier("ballsports", "custom_pingpong_paddle"), "inventory");

	private PaddleModelPlugin() {
	}

	public static void register() {
		ModelLoadingPlugin.register(new PaddleModelPlugin());
		io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.info("[ballsports] 已注册球拍模型替换插件（等待资源重载烘焙）");
	}

	@Override
	public void onInitializeModelLoader(Context pluginContext) {
		pluginContext.modifyModelAfterBake().register(ModelModifier.WRAP_PHASE, (model, context) -> {
			Identifier id = context.id();
			// 仅记录本模组命名空间的模型烘焙回调，过滤无关的原版方块/物品日志噪声
			if (id != null && "ballsports".equals(id.getNamespace())) {
				io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.info(
						"[ballsports] 模型烘焙回调：收到 {}（期望 {}）", id, PADDLE_MODEL);
			}
			if (model == null) {
				return model;
			}
			if (CUSTOM_PADDLE_MODEL.equals(id)) {
				return PaddleBakedModel.forCustomPaddle(model);
			}
			if (!PADDLE_MODEL.equals(id)) {
				return model;
			}
			io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.info("[ballsports] 球拍模型已换成代码生成的几何");
			return new PaddleBakedModel(model, true);
		});
	}
}
