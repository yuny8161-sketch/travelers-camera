package com.framebound.block;

import com.framebound.ClientBridge;
import com.framebound.ModItems;
import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

/**
 * Tabletop scenic lectern / album stand for displaying a Traveler's Album at home
 * so friends in multiplayer can browse and enter shared scenery together.
 */
public class AlbumStandBlock extends BaseEntityBlock {
    public static final MapCodec<AlbumStandBlock> CODEC = simpleCodec(AlbumStandBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty HAS_ALBUM = BooleanProperty.create("has_album");

    public static final double DESK_Y = 11.5;
    public static final float TILT = 22.5f;
    private static final VoxelShape[] SHAPES = new VoxelShape[8];

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (int book=0;book<2;book++) {
                var shape=Shapes.or(Block.box(1.5,0,1.5,14.5,1.5,14.5),
                        Block.box(2.25,1.5,2.25,13.75,2.25,13.75),
                        Block.box(4,2.25,4,12,3.5,12),
                        Block.box(5,3.5,5,11,8.5,11),
                        Block.box(4.5,8.5,4.5,11.5,9.25,11.5));
                // Approximate the rotated plane in one-pixel strips. Local +Z faces the reader.
                double angle=Math.toRadians(TILT);
                for (int i=-6;i<6;i++) {
                    double z=(i+.5)*Math.cos(angle);
                    double y=DESK_Y-z*Math.tan(angle);
                    double top=i==5 ? 1.08 : (book==1 && i>=-5 ? 1.15 : .18);
                    shape=Shapes.or(shape,strip(facing,7,z-.5,z+.5,y-1.45,y+top));
                }
                shape=Shapes.or(shape,strip(facing,4,-3.5,2,9,10.6),
                        strip(facing,1.5,-4.5,-2.5,8.75,12));
                SHAPES[facing.get2DDataValue()+4*book]=shape.optimize();
            }
        }
    }

    private static VoxelShape strip(Direction facing,double half,double lo,double hi,double bottom,double top) {
        int sign=facing.getAxisDirection().getStep();
        double start=8+(sign>0?lo:-hi), end=8+(sign>0?hi:-lo);
        return facing.getAxis()==Direction.Axis.Z
                ? Block.box(8-half,bottom,start,8+half,top,end)
                : Block.box(start,bottom,8-half,end,top,8+half);
    }

    public AlbumStandBlock(Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(HAS_ALBUM, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HAS_ALBUM);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(HAS_ALBUM, false);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()+(state.getValue(HAS_ALBUM)?4:0)];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AlbumStandBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hitResult
    ) {
        if (level.getBlockEntity(pos) instanceof AlbumStandBlockEntity stand && !stand.hasAlbum()
                && stack.is(ModItems.TRAVELER_ALBUM)) {
            if (!level.isClientSide) {
                stand.setAlbumStack(stack.copyWithCount(1));
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
                level.setBlock(pos, state.setValue(HAS_ALBUM, true), Block.UPDATE_ALL);
                level.playSound(null, pos, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 1.0f, 1.0f);
                player.displayClientMessage(
                        Component.translatable("message.framebound.stand_album_placed").withStyle(ChatFormatting.GOLD),
                        true
                );
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (!(level.getBlockEntity(pos) instanceof AlbumStandBlockEntity stand)) {
            return InteractionResult.PASS;
        }
        if (!stand.hasAlbum()) {
            if (!level.isClientSide) {
                player.displayClientMessage(
                        Component.translatable("message.framebound.stand_empty").withStyle(ChatFormatting.GRAY),
                        true
                );
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                ItemStack removed = stand.takeAlbumStack();
                level.setBlock(pos, state.setValue(HAS_ALBUM, false), Block.UPDATE_ALL);
                if (!removed.isEmpty() && !player.getInventory().add(removed)) {
                    player.drop(removed, false);
                }
                level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.7f, 1.0f);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (level.isClientSide) {
            ClientBridge.get().openStandAlbum(pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof AlbumStandBlockEntity stand && stand.hasAlbum()) {
                ItemStack dropped = stand.takeAlbumStack();
                if (!dropped.isEmpty()) {
                    Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, dropped);
                }
            }
            super.onRemove(state, level, pos, newState, movedByPiston);
        }
    }
}
