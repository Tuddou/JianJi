# R8 规则补充
# kotlinx.serialization 1.10 与 Room 均自带 consumer 规则（含 r8 专用规则），默认无需手写。
# 如后续新增通过反射访问的类（如 @Serializable 的多态/自定义 Serializer），在此按需补充 keep 规则。
