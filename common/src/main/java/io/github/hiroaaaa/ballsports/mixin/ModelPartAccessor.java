package io.github.hiroaaaa.ballsports.mixin;

import net.minecraft.client.model.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;
import java.util.Map;

/**
 * 打开 {@link ModelPart} 的私有结构，供 {@code client/ForearmPart} 做几何切割用。
 *
 * <h2>实现约束</h2>
 * <ol>
 *   <li><b>禁止类名字符串反射</b>：生产环境采用 intermediary 命名，必须使用类引用
 *       （{@code ModelPart.Cuboid.class}）与 Mixin Accessor 保证重映射正确。</li>
 *   <li><b>final 字段写入</b>：{@code cuboids} 为 final 字段，需使用 {@code @Mutable} 生成可写 setter。</li>
 *   <li><b>不可变列表替换</b>：{@code cuboids} 原值为 {@code Collections.unmodifiableList(...)}，
 *       必须整体替换为新的可变 {@code ArrayList}，不可直接调用 {@code clear()}/{@code add()}。</li>
 * </ol>
 */
@Mixin(ModelPart.class)
public interface ModelPartAccessor {

	/** {@code ModelPart.cuboids} —— 部件里的方块几何列表 */
	@Accessor("cuboids")
	List<ModelPart.Cuboid> ballsports$getCuboids();

	/**
	 * 替换几何列表。
	 *
	 * <p>{@code @Mutable} 是必需的：字段本身是 final，且原列表是不可变实现，
	 * 所以既不能直接赋值、也不能改内容 —— 只能靠 Mixin 的 mutable accessor 整体换掉。
	 */
	@Mutable
	@Accessor("cuboids")
	void ballsports$setCuboids(List<ModelPart.Cuboid> cuboids);

	/** {@code ModelPart.children} —— 子部件表（把切出来的"小臂"挂进去） */
	@Accessor("children")
	Map<String, ModelPart> ballsports$getChildren();
}
