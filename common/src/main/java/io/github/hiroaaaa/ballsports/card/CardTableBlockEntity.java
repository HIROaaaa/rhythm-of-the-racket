package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.core.util.BlockEntityRenderBounds;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.SeatSpace;
import io.github.hiroaaaa.ballsports.aeroplane.AirGame;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.util.TableSeatPicker;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import io.github.hiroaaaa.ballsports.card.BoardHud.Event;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.Arrays;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge.MaidBindStatus;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge.NearbyMaidInfo;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.card.CardRound.Action;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket;
import net.minecraft.sound.SoundEvent;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public class CardTableBlockEntity extends BlockEntity {
    private final io.github.hiroaaaa.ballsports.core.util.PausedTables.Slot parked =
            new io.github.hiroaaaa.ballsports.core.util.PausedTables.Slot();
    public final io.github.hiroaaaa.ballsports.core.util.TablePause pause =
            new io.github.hiroaaaa.ballsports.core.util.TablePause();

    public static final Identifier ACTION = BallSportsMod.id("card_action");
    public static final Identifier ROSTER = BallSportsMod.id("card_roster");
    public static final Identifier VIEW = BallSportsMod.id("card_view");
    public static final Identifier VOICE = BallSportsMod.id("card_voice");
    public static final Identifier VFX = BallSportsMod.id("card_vfx");
    public static final Identifier FOLIO_VIEW = BallSportsMod.id("folio_view");
    public static final Identifier FOLIO_ACTION = BallSportsMod.id("folio_action");
    public static final Identifier FOLIO_ANIM = BallSportsMod.id("folio_anim");
    /** Reserved channel for future fixed custom maid voice/subtitle bubbles (never used for AI-generated text). */
    public static final Identifier FOLIO_DIALOGUE = BallSportsMod.id("folio_dialogue");
    /** Authoritative S2C spectator mode sync channel (enter/exit + reason). */
    public static final Identifier SPECTATE = BallSportsMod.id("card_spectate");
    /** Special kindOrd sentinel on FOLIO_ACTION used to lock a creature during the SELECTING draft phase. */
    public static final int FOLIO_KIND_DRAFT = 250;
    public static final int ACTION_SET_GAME = 100;
    public static final int ACTION_SET_SEATS = 101;
    public static final int ACTION_SET_DIFFICULTY = 106;
    public static final int ACTION_SEAT_OP = 107;
    public static final int ACTION_SEAT_REMOVE = 108;
    public static final int ACTION_SPECTATE_LEAVE = 112;
    private static final Map<UUID, java.lang.ref.WeakReference<CardTableBlockEntity>> ACTIVE_SPECTATORS =
            new java.util.concurrent.ConcurrentHashMap<UUID, java.lang.ref.WeakReference<CardTableBlockEntity>>();
    /** Seats further than this from the table drop their binding instead of blocking the chairs. */
    public static final double SEAT_REACH = 12.0D;
    public static Consumer<CardTableBlockEntity> openSettings, openGame;
    public static java.util.function.Predicate<BlockPos> clientSpectating;
    private CardRound round;
    private PokerReads pokerReads=new PokerReads();
    private CardRound.View publicView;
    private final CardSnapshot.Cache snapshots=new CardSnapshot.Cache();
    private final CardSnapshot.Spectators spectatorCards=new CardSnapshot.Spectators();
    private final CardTableSpectators spectators=new CardTableSpectators();
    private final java.util.Set<ServerPlayerEntity> watchers=new java.util.HashSet<>();
    private UUID viewer;
    private int roundId,ready,absent,dealer;
    private long deadline, idle;
    private final List<Integer> shoe=new ArrayList<>();
    private static final java.security.SecureRandom RANDOM=new java.security.SecureRandom();

    public CardRound.View display() { return publicView; }
    public CardRound.View hand() { return snapshots.hand(publicView); }
    public void clearPrivateViews() {
        viewer = null;
        snapshots.clear();
        spectatorCards.clear();
        foliosPrivate = null;
        foliosPrivateVersion = -1;
        foliosPrivateViewer = null;
    }

    public void receive(UUID local,int version,int[] data) {
        if (version<revision) return;
        viewer=local;
        CardRound.View incoming=CardSnapshot.decode(data);
        if (incoming==null || incoming.spectator) {
            spectatorCards.receive(version,incoming);
            spectatorView(local);
        } else {
            spectatorCards.receive(version,null);
            snapshots.receive(revision,version,incoming);
        }
    }

    public CardRound.View spectatorView(UUID local) {
        if (clientSpectating != null && clientSpectating.test(pos)) return null;
        return spectatorCards.get(revision,seat(local),rules.spectators() && publicView!=null && local.equals(viewer));
    }
    public boolean waitingForHand() { return snapshots.waiting(revision); }
    public long deadline() { return deadline; }
    public boolean ready(int i) { return (ready & 1<<i)!=0; }
    public int seat(UUID id) {
        for (int i=0;i<rules.seats();i++) if (id.equals(owners[i])) return i;
        return -1;
    }
    public final CardRules rules = new CardRules();
    private final CardVault vault = new CardVault();
    private ItemStack stake = new ItemStack(Items.EMERALD);
    private long morphStartTick = -1;
    private CardLayout fromPreset = rules.layout();
    private int fromSeatCount = rules.seats();
    private boolean firstTick=true, recover, locked, playing;
    private int revision;
    private final UUID[] maids = new UUID[8];
    private final UUID[] owners = new UUID[8];
    private int unoShoutedMask;
    /** Bitmask of seats currently managed by entity-free virtual AI (cleared when match ends or stops). */
    private int virtualAiMask;
    /** Bitmask preserved briefly only for displaying finished card round virtual AI labels without keeping seats active. */
    private int lastRoundVirtualAiMask;
    private final CardSeats seatState = new CardSeats();
    private final CardVoice.Tracker voiceTracker = new CardVoice.Tracker();
    private final MaidNewVoice.Tracker boardVoiceTracker = new MaidNewVoice.Tracker();
    private final CardVoiceSubtitle voiceSubtitle = new CardVoiceSubtitle();
    private int voiceSeq;

    public CardVoiceSubtitle voiceSubtitle() { return voiceSubtitle; }
    public void receiveVoiceSubtitle(int seq, int seatIndex, String speakerName, CardVoice voice, long nowTick) {
        receiveVoiceSubtitle(seq, seatIndex, speakerName, voice, nowTick, -1);
    }

    public void receiveVoiceSubtitle(int seq, int seatIndex, String speakerName, CardVoice voice,
                                     long nowTick, int speakerEntityId) {
        if (rules.voices() && voice != null) {
            voiceSubtitle.push(seq, seatIndex, speakerName, voice, nowTick, speakerEntityId);
        }
    }

    public UUID host() { return seatState.host(); }
    public boolean isHost(UUID id) { return seatState.isHost(id); }
    public int hostSeat() { UUID h = seatState.host(); return h == null ? -1 : seat(h); }

    public CardTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.CARD_TABLE_BLOCK_ENTITY, pos, state);
    }

    public AirGame air;
    public boolean fast;
    public final BoardHud.Feed feed=new BoardHud.Feed();
    private int lastPhase=-1,lastItem,lastRound,lastDoubles;
    private long lastChange=-100;
    public boolean quick(int seat) { return fast && aiSeat(seat); }

    private void emitBoardVoice(int seat, MaidNewVoice voice, double chance) {
        if (!rules.voices() || voice == null || !(world instanceof ServerWorld)) return;
        if (seat < 0 || seat >= 4 || virtualAiSeat(seat) || !maidSeat(seat)) return;
        if (chance < 1.0 && RANDOM.nextDouble() >= chance) return;
        net.minecraft.entity.Entity e = ((ServerWorld) world).getEntity(maids[seat]);
        if (e == null) return;
        java.util.List<UUID> participants = new java.util.ArrayList<UUID>();
        for (int i = 0; i < owners.length; i++) {
            if (owners[i] != null) participants.add(owners[i]);
        }
        participants.addAll(spectators.snapshot());
        MaidNewVoice.emit((ServerWorld) world, e, voice, boardVoiceTracker, false, true, participants);
    }

    private int firstRealBoardMaid(int mask) {
        for (int i = 0; i < 4; i++) {
            if ((mask & (1 << i)) != 0 && !virtualAiSeat(i) && maidSeat(i)) return i;
        }
        return -1;
    }

    private void mood(int seat,boolean happy) {
        if (!maidSeat(seat)) return;
        ServerWorld server=(ServerWorld)world;
        net.minecraft.entity.Entity e=server.getEntity(occupant(seat));
        if (e==null) return;
        server.spawnParticles(happy?ParticleTypes.HEART:ParticleTypes.SMOKE,e.getX(),e.getY()+e.getHeight()+.18,
                e.getZ(),3,.13,.06,.13,.015);
    }
    private void recordBoard() {
        if (folios != null) return;
        long now=world.getTime();
        int mask=party!=null?party.mask:mono!=null?mono.mask:air!=null?air.mask:0;
        if (mask==0) {
            feed.entries.clear();
            lastPhase=-1;
            lastChange=-100;
            lastItem=lastRound=lastDoubles=0;
            return;
        }
        int seat=party!=null?party.turn:mono!=null?mono.turn:air.turn;
        int phase=party!=null?party.phase:mono!=null?mono.phase:air.phase;
        boolean changed=lastPhase!=phase;
        if (party!=null) {
            if (party.used!=0 && party.used!=lastItem) feed.add(Event.ITEM,seat,party.used,now);
            lastItem=party.used;
            if (party.stolen>=0) {
                mood(party.stolen,false);
                emitBoardVoice(party.stolen,MaidNewVoice.PARTY_BAD,1.0);
                feed.add(Event.STEAL,seat,party.stolen+1,now);
                party.stolen=-1;
            }
            if (party.round!=lastRound && party.limit-party.round==2) {
                feed.add(Event.SPRINT,seat,0,now);
                emitBoardVoice(firstRealBoardMaid(party.mask),MaidNewVoice.PARTY_RUSH,1.0);
            }
            lastRound=party.round;
            if (changed && phase==StarlightParty.STAR) {
                feed.add(Event.STAR,seat,party.currentStarCost(),now);
                emitBoardVoice(seat,MaidNewVoice.PARTY_STAR,1.0);
                mood(seat,true);
            }
            if (changed && phase==StarlightParty.INTRO) {
                emitBoardVoice(firstRealBoardMaid(party.mask),MaidNewVoice.PARTY_MINIGAME_START,1.0);
            }
            if (changed && phase==StarlightParty.LAND && party.event==-1) {
                emitBoardVoice(seat,MaidNewVoice.PARTY_BAD,1.0);
            }
            if (changed && (phase==StarlightParty.PRIZE || phase==StarlightParty.WON)) {
                boolean end=phase==StarlightParty.WON;
                int voiceSeat=-1;
                MaidNewVoice voiceLine=null;
                for (int i=0;i<4;i++) if (party.has(i)) {
                    boolean first=(end?party.rank(i):party.arena.place(i))==0;
                    mood(i,first);
                    if (first) feed.add(end?Event.WIN:Event.PRIZE,i,0,now);
                    if (first && !virtualAiSeat(i) && maidSeat(i)) {
                        voiceSeat=i;
                        voiceLine=end?MaidNewVoice.PARTY_WIN:MaidNewVoice.PARTY_MINIGAME_WIN;
                    }
                }
                if (voiceSeat<0 && end) {
                    for (int i=0;i<4;i++) if (party.has(i) && party.bonus[i]!=0 && !virtualAiSeat(i) && maidSeat(i)) {
                        voiceSeat=i;
                        voiceLine=MaidNewVoice.PARTY_BONUS;
                        break;
                    }
                }
                if (voiceSeat<0 && !end) {
                    voiceSeat=firstRealBoardMaid(party.mask);
                    voiceLine=MaidNewVoice.PARTY_MINIGAME_LOSE;
                }
                if (voiceSeat>=0 && voiceLine!=null) emitBoardVoice(voiceSeat,voiceLine,1.0);
            }
        } else if (mono!=null) {
            if (mono.changed!=lastChange) {
                lastChange=mono.changed;
                if (mono.recipient>=0) {
                    feed.add(Event.RENT,seat,-mono.amount,now);
                    if (mono.amount<=-100) { mood(seat,false); mood(mono.recipient,true); }
                } else if (mono.action==Monopoly.CLAIM) feed.add(Event.CLAIM,seat,mono.mark,now);
                else if (mono.action>=Monopoly.BUILD)
                    feed.add(new Event[]{Event.BUILD,Event.SELL,Event.LOAN,Event.REDEEM}[mono.action/32-1],seat,mono.mark,now);
            }
            if (changed && phase==Monopoly.DRAW) feed.add(Event.DRAW,seat,mono.card,now);
            if (changed && phase==Monopoly.OUT) feed.add(Event.OUT,seat,0,now);
            if (changed && phase==Monopoly.JAIL) {
                feed.add(lastPhase==Monopoly.DICE && lastDoubles==2?Event.TRIPLE:Event.JAIL,seat,0,now);
                mood(seat,false);
            }
            int curMult=mono.rentMultiplier(),prevMult=lastRound>0?Monopoly.rentMultiplier(lastRound):1;
            if (mono.round!=lastRound && curMult>prevMult && mono.active())
                feed.add(Event.SPRINT,seat,curMult,now);
            lastRound=mono.round;
            lastDoubles=mono.doubles;
        } else if (changed && phase==AirGame.FLIGHT) {
            AirGame.Route route=air.replay();
            if (route.fly || route.end-air.from>air.die) feed.add(route.fly?Event.FLY:Event.HOP,seat,route.end,now);
            if (air.victims!=0) {
                feed.add(Event.HIT,seat,Integer.bitCount(air.victims),now);
                mood(seat,true);
                for (int i=0;i<4;i++) if ((mask>>i&1)!=0 && (air.victims>>(4*air.color(i))&15)!=0) mood(i,false);
            }
        }
        if (changed && (mono!=null && phase==Monopoly.WON || air!=null && phase==AirGame.WON)) {
            feed.add(Event.WIN,seat,0,now);
            mood(seat,true);
        }
        lastPhase=phase;
    }

    public Monopoly mono;
    public StarlightParty party,oldParty;
    public final PartyArena previousArena=new PartyArena();

    private void partyTick() {
        if (world.getTime()%10==0 && sanitizeSeats()) { syncHost(true); sync(); }
        if (party.phase==StarlightParty.WON && party.age<20) {
            party.age++;
            if (party.age==7) cue(BoardCue.CHAMPION);
            io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(this);
        }
        if (!party.active()) {
            if (virtualAiMask!=0 && party.phase==StarlightParty.WON) { virtualAiMask=0; sync(); }
            return;
        }
        if ((activeBoardSeats()&party.mask)!=party.mask || !airMounted()) { stopTable(); return; }
        int bots=0;
        for (int i=0;i<4;i++) if (aiSeat(i)) bots|=1<<i;
        int before=party.phase,used=party.used;
        party.tick(RANDOM,bots,rules.maidTier(),fast);
        if (party.used!=0 && party.used!=used) emitBoardVoice(party.turn,MaidNewVoice.PARTY_ITEM,1.0);
        if (before!=party.phase && party.phase==StarlightParty.DICE) emitBoardVoice(party.turn,MaidNewVoice.PARTY_DICE,0.35);
        if (before!=party.phase || party.age==0 || used!=party.used) {
            if (before!=party.phase) grantPartyAdvancements();
            sync();
        } else if (party.phase==StarlightParty.PLAY || party.age<=110)
            io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(this);
    }

    private static SoundEvent sample(BoardCue.Tone tone) {
        switch (tone) {
            case HARP: return SoundEvents.BLOCK_NOTE_BLOCK_HARP.value();
            case BELL: return SoundEvents.BLOCK_NOTE_BLOCK_BELL.value();
            case BASS: return SoundEvents.BLOCK_NOTE_BLOCK_BASS.value();
            case CHIME: return SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value();
            case HAT: return SoundEvents.BLOCK_NOTE_BLOCK_HAT.value();
            case PLINK: return SoundEvents.BLOCK_NOTE_BLOCK_PLING.value();
            case XYLO: return SoundEvents.BLOCK_NOTE_BLOCK_XYLOPHONE.value();
            case WOOD: return SoundEvents.BLOCK_WOOD_PLACE;
            case COIN: return SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP;
            case WHOOSH: return SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP;
            case FIRE: return SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST;
            case GLASS: return SoundEvents.BLOCK_GLASS_BREAK;
            case CLANG: return SoundEvents.BLOCK_ANVIL_USE;
            case DOOR: return SoundEvents.BLOCK_IRON_DOOR_CLOSE;
            case PAPER: return SoundEvents.ITEM_BOOK_PAGE_TURN;
            case SNAP: return SoundEvents.ENTITY_ITEM_BREAK;
            case CLICK: return SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON;
            case RING: return SoundEvents.BLOCK_BELL_USE;
            case SHIELD: return SoundEvents.ITEM_SHIELD_BLOCK;
            case BLOW: return SoundEvents.ENTITY_ARROW_SHOOT;
            case HORN: return SoundEvents.BLOCK_NOTE_BLOCK_DIDGERIDOO.value();
            default: throw new AssertionError(tone);
        }
    }
    private final java.util.EnumMap<BoardCue,Long> cues=new java.util.EnumMap<>(BoardCue.class);
    private void cue(BoardCue cue) {
        long now=world.getTime();
        if (cues.containsKey(cue) || rules.soundRadius(3)==0) return;
        cues.put(cue,now);
        float pitch=cue==BoardCue.ROLL && party!=null?.75f+party.age*.08f:cue.pitches[0];
        broadcast(sample(cue.tone),cue.volume,pitch,rules.soundRadius(3));
    }
    private static final class ScheduledSound {
        final long atTick;
        final BoardCue.Tone tone;
        final float volume,pitch;
        ScheduledSound(long atTick,BoardCue.Tone tone,float volume,float pitch) {
            this.atTick=atTick; this.tone=tone; this.volume=volume; this.pitch=pitch;
        }
    }
    private final List<ScheduledSound> monoSounds=new ArrayList<>();
    private long lastMonoDiceFx=-100,lastMonoCardFx=-100;
    private int lastMonoStep=-1;
    private void playMonoAudio(MonopolyAudio.Event ev,boolean fastTurn) {
        long now=world.getTime();
        int radius=rules.soundRadius(3);
        if (radius==0) return;
        for (MonopolyAudio.Step step:ev.steps) {
            int delay=BoardHud.delay(step.delay,fastTurn);
            if (delay<=0) broadcast(sample(step.tone),step.volume,step.pitch,radius);
            else monoSounds.add(new ScheduledSound(now+delay,step.tone,step.volume,step.pitch));
        }
    }
    private static BoardCue monoLegacyCue(MonopolyAudio.Event ev) {
        switch (ev) {
            case DICE_ROLL: case DICE_DOUBLES: return BoardCue.DICE;
            case CLAIM: case MONOPOLY: return BoardCue.CLAIM;
            case RENT_SMALL: case RENT_BIG: case SALARY: return BoardCue.RENT;
            case BUILD_HOUSE: case SELL_HOUSE: return BoardCue.BUILD;
            case BUILD_HOTEL: return BoardCue.HOTEL;
            case LOAN: case REDEEM: return BoardCue.LOAN;
            case JAIL: case UNJAIL: return BoardCue.JAIL;
            case DRAW_CARD: case CARD_GOOD: case CARD_BAD: return BoardCue.DRAW;
            case BANKRUPT: return BoardCue.OUT;
            case CHAMPION: return BoardCue.CHAMPION;
        }
        return BoardCue.DICE;
    }
    private void playCues() {
        long now=world.getTime();
        int radius=rules.soundRadius(3);
        if (!monoSounds.isEmpty()) {
            monoSounds.removeIf(s->{
                if (radius==0) return true;
                if (now>=s.atTick) {
                    broadcast(sample(s.tone),s.volume,s.pitch,radius);
                    return true;
                }
                return false;
            });
        }
        if (cues.isEmpty()) return;
        cues.entrySet().removeIf(e->{
            BoardCue cue=e.getKey();
            long age=now-e.getValue();
            if (radius==0 || age>=3*cue.pitches.length || age<0) return true;
            if (age>0 && age%3==0) broadcast(sample(cue.tone),cue.volume,cue.pitches[(int)age/3],radius);
            return false;
        });
    }
    private static net.minecraft.particle.DustParticleEffect monoDust(int rgb,float scale) {
        return new net.minecraft.particle.DustParticleEffect(
                new org.joml.Vector3f(((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f),scale);
    }
    private void monoParticleLocal(net.minecraft.particle.ParticleEffect fx,double lx,double ly,double lz,
                                   int count,double dx,double dy,double dz,double speed) {
        if (!(world instanceof ServerWorld)) return;
        Direction front=getCachedState().get(Properties.HORIZONTAL_FACING);
        double[] o=MonopolyFx.worldOffset(lx,ly,lz,front.getOffsetX(),front.getOffsetZ());
        ((ServerWorld)world).spawnParticles(fx,pos.getX()+o[0],pos.getY()+o[1],pos.getZ()+o[2],count,dx,dy,dz,speed);
    }
    private void monoRingLocal(net.minecraft.particle.ParticleEffect fx,double lx,double ly,double lz,double radius,int points) {
        for (int i=0;i<points;i++) {
            double ang=2.0*Math.PI*i/points;
            monoParticleLocal(fx,lx+Math.cos(ang)*radius,ly,lz+Math.sin(ang)*radius,1,0,0.015,0,0.008);
        }
    }
    private void monoRentArc(int fromSeat,int toSeat,int amountAbs) {
        double[] src=MonopolyFx.tokenLocal(mono,fromSeat);
        double[] dst=toSeat<0?new double[]{0,1.08,0}:MonopolyFx.tokenLocal(mono,toSeat);
        int dots=MonopolyFx.rentParticleCount(amountAbs);
        net.minecraft.particle.DustParticleEffect gold=monoDust(MonopolyFx.GOLD_RGB,0.68F);
        for (int i=0;i<dots;i++) {
            double t=(i+0.5)/dots;
            double[] p=MonopolyFx.arcPoint(src,dst,t);
            monoParticleLocal(gold,p[0],p[1],p[2],1,0.015,0.015,0.015,0.01);
            if (amountAbs>=MonopolyAudio.BIG_RENT_THRESHOLD && i%3==0)
                monoParticleLocal(ParticleTypes.WAX_ON,p[0],p[1]+0.02,p[2],1,0.02,0.02,0.02,0.015);
        }
    }
    private void monoConfetti(int count) {
        int[] palette={MonopolyFx.GOLD_RGB,MonopolyFx.SEAT_RGB[0],MonopolyFx.SEAT_RGB[2],MonopolyFx.EMERALD_RGB,MonopolyFx.FATE_RGB};
        for (int i=0;i<count;i++) {
            double ang=RANDOM.nextDouble()*Math.PI*2;
            double r=0.1+RANDOM.nextDouble()*0.55;
            double y=1.18+RANDOM.nextDouble()*0.42;
            monoParticleLocal(monoDust(palette[i%palette.length],0.85F),Math.cos(ang)*r,y,Math.sin(ang)*r,1,0.08,0.06,0.08,0.04);
        }
        monoParticleLocal(ParticleTypes.FIREWORK,0,1.38,0,Math.max(2,count/3),0.22,0.12,0.22,0.05);
    }
    public AirGame oldAir;
    public Monopoly oldMono;
    public FolioTableSession folios, oldFolios;
    public FolioSyncSnapshot.PublicView foliosPublic;
    private FolioSyncSnapshot.PrivateView foliosPrivate;
    private int foliosPrivateVersion = -1;
    private UUID foliosPrivateViewer;
    public boolean swapping;
    public boolean board() { return rules.game().board(); }

    public FolioSyncSnapshot.PrivateView foliosPrivate(UUID local) {
        if (folios == null || local == null || !local.equals(foliosPrivateViewer) || seat(local) < 0) return null;
        return foliosPrivate;
    }

    public int foliosPrivateVersion() {
        return foliosPrivateVersion;
    }

    public void receiveFolioPrivate(UUID local, int version, int[] data) {
        if (version < foliosPrivateVersion) return;
        foliosPrivateVersion = version;
        foliosPrivateViewer = local;
        foliosPrivate = data == null || data.length == 0 ? null : FolioSyncSnapshot.PrivateView.decode(data);
    }

    private void updateBoard() {
        cues.clear();
        monoSounds.clear();
        lastMonoDiceFx=lastMonoCardFx=-100;
        lastMonoStep=-1;
        oldAir=air;
        oldMono=mono;
        oldParty=party;
        oldFolios=folios;
        party=rules.game()==CardRules.Game.STARLIGHT?new StarlightParty():null;
        if (party!=null) party.audio=this::cue;
        air=rules.game()==CardRules.Game.AEROPLANE?new AirGame():null;
        mono=rules.game()==CardRules.Game.MONOPOLY?new Monopoly():null;
        folios=rules.game()==CardRules.Game.SPIRIT_FOLIOS?new FolioTableSession():null;
        foliosPublic=null;
        foliosPrivate=null;
        foliosPrivateVersion=-1;
    }

    private void monoTick() {
        if (world.getTime()%10==0 && sanitizeSeats()) { syncHost(true); sync(); }
        if (!mono.active()) {
            if (virtualAiMask!=0 && mono.phase==Monopoly.WON) { virtualAiMask=0; sync(); }
            if (mono.phase==Monopoly.WON && world.getTime()-mono.since<=28 && (world.getTime()-mono.since)%7==0)
                monoConfetti(6);
            return;
        }
        if (mono.mask!=(mono.mask&activeBoardSeats()) || !airMounted()) { stopTable(); return; }
        long now=world.getTime();
        boolean fastTurn=quick(mono.turn);
        int prevTurn=mono.turn,prevJail=mono.jail[prevTurn],prevMult=mono.rentMultiplier();
        if (mono.phase==Monopoly.MOVE) {
            int step=Math.min(mono.steps,Math.max(0,(int)((now-mono.since)/Math.max(1,BoardHud.delay(5,fastTurn)))));
            if (step>lastMonoStep && step>0 && step<=mono.steps) {
                lastMonoStep=step;
                broadcast(sample(BoardCue.Tone.WOOD),MonopolyAudio.stepVolume(),MonopolyAudio.stepPitch(step-1),rules.soundRadius(3));
            }
        } else lastMonoStep=-1;
        if (mono.phase==Monopoly.DICE && now-mono.since==BoardHud.delay(22,fastTurn) && lastMonoDiceFx!=mono.since) {
            lastMonoDiceFx=mono.since;
            if (mono.d1==mono.d2) {
                playMonoAudio(MonopolyAudio.Event.DICE_DOUBLES,fastTurn);
                emitBoardVoice(mono.turn,MaidNewVoice.MONO_DOUBLES,1.0);
                monoRingLocal(monoDust(MonopolyFx.GOLD_RGB,0.78F),-0.32,1.06,-0.32,0.28,12);
                monoParticleLocal(ParticleTypes.WAX_ON,-0.32,1.12,-0.32,6,0.18,0.06,0.12,0.02);
            }
        }
        if (mono.phase==Monopoly.DRAW && now-mono.since==BoardHud.delay(22,fastTurn) && lastMonoCardFx!=mono.since) {
            lastMonoCardFx=mono.since;
            playMonoAudio(MonopolyAudio.cardRevealEvent(mono.card),fastTurn);
            emitBoardVoice(mono.turn,MonopolyAudio.isPositiveCard(mono.card)
                    ?MaidNewVoice.MONO_CARD_GOOD:MaidNewVoice.MONO_CARD_BAD,1.0);
            boolean fate=mono.card>=6;
            double cz=fate?0.42:-0.42;
            monoParticleLocal(monoDust(fate?MonopolyFx.FATE_RGB:MonopolyFx.GOLD_RGB,0.82F),0,1.28,cz,10,0.16,0.10,0.12,0.025);
            monoParticleLocal(fate?ParticleTypes.ENCHANT:ParticleTypes.WAX_ON,0,1.30,cz,8,0.16,0.10,0.12,0.03);
        }
        if (mono.advance(RANDOM,now,fastTurn)) {
            if (mono.phase==Monopoly.WON) {
                playMonoAudio(MonopolyAudio.Event.CHAMPION,false);
                emitBoardVoice(mono.turn,MaidNewVoice.MONO_WIN,1.0);
                monoConfetti(14);
                grantBoardWinAdvancement(mono.mask, mono.turn, "monopoly_win");
            } else if (mono.phase==Monopoly.JAIL) {
                playMonoAudio(MonopolyAudio.Event.JAIL,fastTurn);
                emitBoardVoice(mono.turn,MaidNewVoice.MONO_JAIL,1.0);
                double[] jailTile=MonopolyFx.tileLocal(8);
                monoRingLocal(monoDust(MonopolyFx.SMOKE_RGB,0.92F),jailTile[0],jailTile[1]+0.05,jailTile[2],0.12,10);
                monoParticleLocal(ParticleTypes.SMOKE,jailTile[0],jailTile[1]+0.06,jailTile[2],6,0.08,0.04,0.08,0.015);
            } else if (mono.phase==Monopoly.DRAW) {
                playMonoAudio(MonopolyAudio.Event.DRAW_CARD,fastTurn);
            } else if (mono.phase==Monopoly.OUT) {
                playMonoAudio(MonopolyAudio.Event.BANKRUPT,fastTurn);
                emitBoardVoice(mono.turn,MaidNewVoice.MONO_BANKRUPT,1.0);
                double[] tok=MonopolyFx.tokenLocal(mono,mono.turn);
                monoParticleLocal(monoDust(MonopolyFx.BANKRUPT_RGB,0.85F),tok[0],tok[1],tok[2],14,0.10,0.10,0.10,0.025);
                monoParticleLocal(ParticleTypes.SMOKE,tok[0],tok[1],tok[2],8,0.08,0.08,0.08,0.015);
            } else if (mono.changed==now && mono.recipient>=0 && mono.amount<0) {
                int abs=-mono.amount;
                playMonoAudio(MonopolyAudio.rentEvent(abs),fastTurn);
                emitMonoRentVoice(mono.turn,mono.recipient,abs);
                monoRentArc(mono.turn,mono.recipient,abs);
            } else if (mono.changed==now && mono.action==Monopoly.END && mono.amount<0) {
                int abs=-mono.amount;
                playMonoAudio(MonopolyAudio.rentEvent(abs),fastTurn);
                if (abs>=MonopolyAudio.BIG_RENT_THRESHOLD) emitBoardVoice(mono.turn,MaidNewVoice.MONO_RENT_OUT_BIG,1.0);
                monoRentArc(mono.turn,-1,abs);
            } else if (mono.action==Monopoly.MOVE && mono.changed==now) {
                playMonoAudio(MonopolyAudio.Event.SALARY,fastTurn);
                double[] tok=MonopolyFx.tokenLocal(mono,mono.turn);
                monoParticleLocal(ParticleTypes.WAX_ON,tok[0],tok[1]+0.08,tok[2],10,0.10,0.08,0.10,0.03);
                monoParticleLocal(monoDust(MonopolyFx.GOLD_RGB,0.75F),tok[0],tok[1]+0.06,tok[2],8,0.09,0.07,0.09,0.025);
            }
            if (prevJail>0 && mono.jail[prevTurn]==0 && mono.phase!=Monopoly.JAIL) {
                playMonoAudio(MonopolyAudio.Event.UNJAIL,fastTurn);
                emitBoardVoice(prevTurn,MaidNewVoice.MONO_UNJAIL,1.0);
            }
            if (mono.active() && mono.rentMultiplier()>prevMult) {
                int mult=mono.rentMultiplier();
                if (rules.soundRadius(3)>0)
                    broadcast(sample(BoardCue.Tone.BELL),0.50F,1.25F,rules.soundRadius(3));
                Text alert=Text.translatable("mono.ballsports.inflation_notice",mono.round,mult);
                for (int s=0;s<4;s++) if (occupant(s)!=null && !virtualAiSeat(s) && !maidSeat(s)) {
                    ServerPlayerEntity p=world.getServer().getPlayerManager().getPlayer(occupant(s));
                    if (p!=null) p.sendMessage(alert,true);
                }
            }
            sync();
        } else if (mono.duration()==0 && aiSeat(mono.turn) && now-Math.max(mono.changed,mono.since)>=BoardHud.delay(26,fast))
            monoMove(mono.choose(rules.maidTier(),java.util.concurrent.ThreadLocalRandom.current()),now);
    }

    private void emitMonoRentVoice(int payer,int payee,int abs) {
        if (abs>=MonopolyAudio.BIG_RENT_THRESHOLD) {
            if (!virtualAiSeat(payee) && maidSeat(payee)) emitBoardVoice(payee,MaidNewVoice.MONO_RENT_IN_BIG,1.0);
            else emitBoardVoice(payer,MaidNewVoice.MONO_RENT_OUT_BIG,1.0);
        } else {
            emitBoardVoice(payee,MaidNewVoice.MONO_RENT_IN_SMALL,0.75);
        }
    }

    private void monoMove(int code,long now) {
        int actor=mono.turn,prevJail=mono.jail[actor];
        boolean fastTurn=quick(actor);
        if (!mono.act(code,RANDOM,now)) return;
        int tile=code&31;
        int housesAfter = (code >= Monopoly.BUILD && code < Monopoly.SELL) ? mono.houses[tile] : 0;
        if (io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.isMonopolyEstateAction(
                code, Monopoly.CLAIM, Monopoly.BUILD, Monopoly.SELL, housesAfter)) {
            ServerPlayerEntity actorPlayer = advPlayer(actor);
            if (actorPlayer != null) {
                io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(actorPlayer, "monopoly_estate");
            }
        }
        if (code==Monopoly.THROW) {
            playMonoAudio(MonopolyAudio.Event.DICE_ROLL,fastTurn);
        } else if (code==Monopoly.CLAIM) {
            int lot=mono.pos[actor];
            double[] tc=MonopolyFx.tileLocal(lot);
            monoRingLocal(monoDust(MonopolyFx.seatColor(actor),0.74F),tc[0],tc[1]+0.04,tc[2],0.11,10);
            if (mono.monopoly(lot)) {
                playMonoAudio(MonopolyAudio.Event.MONOPOLY,fastTurn);
                emitBoardVoice(actor,MaidNewVoice.MONO_MONOPOLY,1.0);
                for (int pair:MonopolyFx.colorGroupTiles(Monopoly.GROUP[lot])) {
                    double[] pc=MonopolyFx.tileLocal(pair);
                    monoRingLocal(monoDust(MonopolyFx.GOLD_RGB,0.78F),pc[0],pc[1]+0.06,pc[2],0.12,10);
                    monoParticleLocal(ParticleTypes.WAX_ON,pc[0],pc[1]+0.08,pc[2],5,0.08,0.04,0.08,0.02);
                }
            } else {
                playMonoAudio(MonopolyAudio.Event.CLAIM,fastTurn);
                emitBoardVoice(actor,MaidNewVoice.MONO_BUY,0.75);
            }
        } else if (code>=Monopoly.BUILD && code<Monopoly.SELL) {
            double[] tc=MonopolyFx.tileLocal(tile);
            if (mono.houses[tile]==5) {
                playMonoAudio(MonopolyAudio.Event.BUILD_HOTEL,fastTurn);
                emitBoardVoice(actor,MaidNewVoice.MONO_HOTEL,1.0);
                monoParticleLocal(monoDust(MonopolyFx.CRIMSON_RGB,0.88F),tc[0],tc[1]+0.08,tc[2],10,0.09,0.08,0.09,0.03);
                monoParticleLocal(monoDust(MonopolyFx.GOLD_RGB,0.80F),tc[0],tc[1]+0.10,tc[2],10,0.09,0.09,0.09,0.035);
                monoParticleLocal(ParticleTypes.FIREWORK,tc[0],tc[1]+0.12,tc[2],5,0.06,0.08,0.06,0.03);
            } else {
                playMonoAudio(MonopolyAudio.Event.BUILD_HOUSE,fastTurn);
                emitBoardVoice(actor,MaidNewVoice.MONO_HOUSE,0.75);
                monoParticleLocal(monoDust(MonopolyFx.WOOD_RGB,0.68F),tc[0],tc[1]+0.05,tc[2],7,0.07,0.06,0.07,0.02);
                monoParticleLocal(monoDust(MonopolyFx.EMERALD_RGB,0.72F),tc[0],tc[1]+0.07,tc[2],6,0.07,0.06,0.07,0.02);
            }
        } else if (code>=Monopoly.SELL && code<Monopoly.LOAN) {
            playMonoAudio(MonopolyAudio.Event.SELL_HOUSE,fastTurn);
        } else if (code>=Monopoly.LOAN && code<Monopoly.REDEEM) {
            playMonoAudio(MonopolyAudio.Event.LOAN,fastTurn);
        } else if (code>=Monopoly.REDEEM) {
            playMonoAudio(MonopolyAudio.Event.REDEEM,fastTurn);
            double[] tc=MonopolyFx.tileLocal(tile);
            monoParticleLocal(monoDust(MonopolyFx.EMERALD_RGB,0.72F),tc[0],tc[1]+0.06,tc[2],6,0.08,0.05,0.08,0.02);
        } else if (prevJail>0 && mono.jail[actor]==0 && (code==Monopoly.PASS || code==Monopoly.PAY)) {
            playMonoAudio(MonopolyAudio.Event.UNJAIL,fastTurn);
            emitBoardVoice(actor,MaidNewVoice.MONO_UNJAIL,1.0);
        } else if (mono.changed==now && mono.recipient>=0 && mono.amount<0) {
            int abs=-mono.amount;
            playMonoAudio(MonopolyAudio.rentEvent(abs),fastTurn);
            emitMonoRentVoice(actor,mono.recipient,abs);
            monoRentArc(actor,mono.recipient,abs);
        } else {
            sound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON,.33f,1.2f);
        }
        sync();
    }
    public static final int AIR_ACTION=110;

    private int airSeats() {
        int mask=0;
        for (int i=0;i<4;i++) if (occupant(i)!=null) mask|=1<<i;
        return mask;
    }

    private int activeBoardSeats() {
        return airSeats() | (virtualAiMask & 15);
    }

    private boolean airMounted() {
        for (int i=0;i<4;i++) if (occupant(i)!=null &&
                !mounted(((ServerWorld)world).getEntity(occupant(i)))) return false;
        return true;
    }

    private void airAction(ServerPlayerEntity player,int action,int value) {
        int seat=seat(player.getUuid());
        boolean seated=seat>=0 && mounted(player);
        if (action==24 && seated) { player.stopRiding(); return; }
        if (!seated && host()!=null && !player.hasPermissionLevel(2)) return;
        if (action!=AIR_ACTION) return;
        long now=world.getTime();
        if (!playing) {
            if (value==0) {
                if (folios!=null) reconcileMaidSeats((ServerWorld)world);
                if (!airMounted()) {
                    player.sendMessage(Text.translatable("card.ballsports.waiting"),true);
                    return;
                }
                int fillMask=CardSeats.planVirtualAiFill(rules.game(),rules.seats(),owners,maids);
                int startMask=(airSeats() | fillMask) & 15;
                if (Integer.bitCount(startMask)<2) {
                    player.sendMessage(Text.translatable("card.ballsports.waiting"),true);
                    return;
                }
                virtualAiMask=fillMask;
                boardVoiceTracker.reset();
                feed.entries.clear();
                lastChange=-100;
                lastPhase=-1;
                lastRound=lastDoubles=lastItem=0;
                if (folios!=null) {
                    FolioHostBridge.provider().reloadConfig();
                    folios.start(RANDOM.nextLong(),now,false);
                    sound(SoundEvents.ITEM_BOOK_PAGE_TURN,.55f,.92f);
                    emitFolioVoice(folios.selectStartVoice(folioRealMaidMask(), now, RANDOM), now);
                } else if (party!=null) party.start(startMask,RANDOM);
                else if (mono!=null) mono.start(startMask,now);
                else air.start(startMask,now);
            } else if (folios!=null) {
                if (value==1) folios.settings.cycleDifficulty();
                else if (value==2) folios.settings.toggleLlm();
                else if (value==3) folios.settings.cycleTimeout();
                else if (value==4) folios.settings.toggleWeather();
                else if (value==6) folios.settings.toggleXpEnchant();
                else if (value==7) folios.settings.cycleDraftChoices();
                else if (value==8) folios.settings.cycleAiPace();
                else if (value>=10 && value<=13) folios.settings.cycleSeatTrait(value-10);
                else return;
            } else if (party!=null && (value==1 || value==2)) {
                if (value==1) party.limit=party.limit%15+5;
                else party.initial=(party.initial+5)%35;
            } else if (mono!=null && value>=1 && value<=3) {
                if (value==1) mono.initial=mono.initial==2500?1500:mono.initial+500;
                if (value==2) mono.salary=mono.salary==300?100:mono.salary+100;
                if (value==3) mono.limit=mono.limit==30?40:mono.limit==40?50:mono.limit==50?0:30;
            } else if (air!=null && value>=1 && value<=4) air.options^=1<<(value-1);
            else if (value==200) fast=!fast;
            else if (value==5) rules.selectMaidDifficulty((rules.maidTier()+1)%5);
            else return;
        } else {
            if (folios!=null) return;
            if (party!=null) {
                int before = party.phase;
                if (seated && party.act(seat,value,RANDOM) && value<64) {
                    if (before!=party.phase && party.phase==StarlightParty.STAR) {
                        ServerPlayerEntity starPlayer = advPlayer(party.turn);
                        if (starPlayer != null) {
                            io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(starPlayer, "party_first_star");
                        }
                    }
                    sync();
                }
                return;
            }
            if (mono!=null) {
                if (seated && mono.turn==seat) monoMove(value,now);
                return;
            }
            if (!seated || air.turn!=seat) return;
            if (value==6 && air.phase==AirGame.ROLL) air.roll(1+RANDOM.nextInt(6),now);
            else if (value>=16 && value<32 && air.phase==AirGame.PICK) {
                air.move(value-16,now);
                if (air.phase==AirGame.FLIGHT) {
                    AirGame.Route r = air.replay();
                    if (io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.isAeroplaneFirstAction(
                            air.from, r.end, air.die, r.fly, air.victims)) {
                        io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(player, "aeroplane_first_action");
                    }
                }
            }
            else return;
        }
        sync();
    }

    private void airTick() {
        long now=world.getTime();
        if (now%10==0 && sanitizeSeats()) { syncHost(true); sync(); }
        if (!playing) {
            if (virtualAiMask!=0 && air.phase==AirGame.WON) { virtualAiMask=0; sync(); }
            return;
        }
        if (air.mask!=activeBoardSeats() || !airMounted()) { stopTable(); return; }
        long elapsed=now-air.since;
        boolean fastTurn=quick(air.turn);
        if (air.phase==AirGame.DICE && (elapsed==BoardHud.delay(13,fastTurn) || elapsed==BoardHud.delay(19,fastTurn) || elapsed==BoardHud.delay(23,fastTurn)))
            sound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON,.45f,1.4f);
        if (air.phase==AirGame.FLIGHT && elapsed>0 && elapsed<=air.duration) {
            int end=air.planes[air.moving];
            int landing=air.duration-(air.victims!=0 || end==56?14:0);
            if (elapsed==BoardHud.delay(landing,fastTurn) && air.victims!=0) {
                cue(BoardCue.CRASH);
                if (!virtualAiSeat(air.turn) && maidSeat(air.turn)) {
                    emitBoardVoice(air.turn,MaidNewVoice.AIR_KNOCK,1.0);
                } else {
                    for (int i=0;i<4;i++) {
                        if ((air.mask>>i&1)!=0 && (air.victims>>(4*air.color(i))&15)!=0
                                && !virtualAiSeat(i) && maidSeat(i)) {
                            emitBoardVoice(i,MaidNewVoice.AIR_KNOCKED,1.0);
                            break;
                        }
                    }
                }
            }
            else if (elapsed==BoardHud.delay(landing,fastTurn) && end==56) {
                cue(BoardCue.HOME);
                emitBoardVoice(air.turn,MaidNewVoice.AIR_GOAL,1.0);
            }
            else if (elapsed==BoardHud.delay(4*air.die,fastTurn) && air.from>=0 && air.from+air.die==14 && end==30) {
                cue(BoardCue.HOP);
                emitBoardVoice(air.turn,MaidNewVoice.AIR_JUMP,0.80);
            }
            else if (elapsed==BoardHud.delay(4*(air.die+1),fastTurn) && air.from>=0 && air.from+air.die==14 && end==30) {
                cue(BoardCue.FLY);
                emitBoardVoice(air.turn,MaidNewVoice.AIR_SHORTCUT,1.0);
            }
            else if (elapsed==BoardHud.delay(4*air.die,fastTurn) && air.from>=0 && end-air.from>=12) {
                cue(BoardCue.FLY);
                emitBoardVoice(air.turn,MaidNewVoice.AIR_SHORTCUT,1.0);
            }
            else if (elapsed==1 && air.from<0) {
                cue(BoardCue.TAKEOFF);
                emitBoardVoice(air.turn,MaidNewVoice.AIR_TAKEOFF,0.80);
            }
            else if (elapsed==BoardHud.delay(4*air.die,fastTurn) && end-air.from>air.die) {
                cue(BoardCue.HOP);
                emitBoardVoice(air.turn,MaidNewVoice.AIR_JUMP,0.80);
            }
            else if (elapsed==BoardHud.delay(landing-4,fastTurn) && end==34 && air.from+air.die==18) {
                cue(BoardCue.HOP);
                emitBoardVoice(air.turn,MaidNewVoice.AIR_JUMP,0.80);
            }
            else if (elapsed<=landing && (elapsed%4==0 || elapsed==BoardHud.delay(landing,fastTurn)))
                sound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_OFF,.3f,1.6f);
        }
        int prevAirTurn=air.turn,prevAirSixes=air.sixes;
        if (air.advance(now,BoardHud.delay(air.duration,quick(air.turn)))) {
            if (air.phase==AirGame.PASS && prevAirSixes==3 && (air.options&AirGame.PENALTY)!=0)
                emitBoardVoice(prevAirTurn,MaidNewVoice.AIR_TRIPLE_SIX,1.0);
            if (air.phase==AirGame.WON) {
                virtualAiMask=0;
                cue(BoardCue.CHAMPION);
                emitBoardVoice(air.turn,MaidNewVoice.AIR_WIN,1.0);
                grantBoardWinAdvancement(air.mask, air.turn, "aeroplane_win");
            }
            sync();
        } else if (aiSeat(air.turn) && elapsed>=BoardHud.delay(22+rules.maidTier()*3,fast)) {
            if (air.phase==AirGame.ROLL) air.roll(1+RANDOM.nextInt(6),now);
            else if (air.phase==AirGame.PICK) air.move(air.choose(rules.maidDifficulty(),RANDOM),now);
            else return;
            sync();
        }
    }

    private void foliosTick() {
        long now = world.getTime();
        if (now % 10 == 0 && sanitizeSeats()) { syncHost(true); sync(); }
        if (!folios.active()) {
            if (virtualAiMask != 0 && !playing) { virtualAiMask = 0; sync(); }
            return;
        }
        int aiMask = folioAiMask();
        int discMask = 0;
        for (int i = 0; i < 4; i++) {
            if ((aiMask & (1 << i)) == 0 && owners[i] != null && online(i) == null) discMask |= (1 << i);
        }
        int actor = folios.actorSeat();
        io.github.hiroaaaa.ballsports.folios.api.ai.DecisionClient client = null;
        if (!folios.selecting() && actor >= 0 && (aiMask & (1 << actor)) != 0 && folios.settings.llmEnabled()
                && folios.match() != null && !folios.match().decisionPending()) {
            Entity maidEntity = maidSeat(actor) ? ((ServerWorld) world).getEntity(maids[actor]) : null;
            client = FolioHostBridge.provider().decisionClientFor(maidEntity);
        }
        FolioTableSession.StepOutcome outcome = folios.tick(
                now, System.currentTimeMillis(), aiMask, discMask, false, client,
                FolioHostBridge.provider().timeoutMs());
        if (outcome.changed) {
            if (folios.match() != null) {
                String rejected = folios.match().lastRejectedSummary();
                if (!rejected.isEmpty()) {
                    BallSportsMod.LOGGER.debug("[ballsports] Spirit Folios LLM team-safety fallback: {}", rejected);
                }
            }
            handleFolioOutcome(outcome);
        }
    }

    private int folioAiMask() {
        int mask = 0;
        for (int i = 0; i < 4; i++) {
            if (aiSeat(i)) mask |= (1 << i);
        }
        return mask;
    }

    private int folioRealMaidMask() {
        int mask = 0;
        for (int i = 0; i < 4; i++) {
            if (maidSeat(i) && !virtualAiSeat(i)) mask |= (1 << i);
        }
        return mask;
    }

    private void emitFolioVoice(FolioVoiceArbiter.Cue cue, long nowTick) {
        if (!rules.voices() || cue == null || cue.voice == null || folios == null || !(world instanceof ServerWorld)) {
            return;
        }
        if (cue.seat < 0 || cue.seat >= 4 || virtualAiSeat(cue.seat) || !maidSeat(cue.seat)) {
            return;
        }
        ServerWorld server = (ServerWorld) world;
        Entity maid = server.getEntity(maids[cue.seat]);
        if (maid == null || !maid.isAlive()) {
            return;
        }
        List<UUID> participants = new ArrayList<UUID>(4 + spectators.count());
        for (int i = 0; i < 4 && i < owners.length; i++) {
            if (owners[i] != null) participants.add(owners[i]);
        }
        participants.addAll(spectators.snapshot());
        if (MaidNewVoice.emit(server, maid, cue.voice, null, false, true, participants)) {
            folios.commitVoice(cue, nowTick);
        }
    }

    private void handleFolioOutcome(FolioTableSession.StepOutcome outcome) {
        if (outcome == null || !outcome.changed) return;
        ServerWorld server = (ServerWorld) world;
        if (outcome.actorSeat >= 0 && outcome.soundCue != FolioTableSession.SOUND_NONE) {
            gesture(outcome.actorSeat, true);
        }
        if (outcome.actorSeat >= 0 && maidSeat(outcome.actorSeat) && !virtualAiSeat(outcome.actorSeat)) {
            Entity maid = server.getEntity(maids[outcome.actorSeat]);
            if (maid instanceof LivingEntity && mounted(maid)) {
                LivingEntity rider = (LivingEntity) maid;
                rider.swingHand(rider.getMainArm() == Arm.RIGHT ? Hand.MAIN_HAND : Hand.OFF_HAND, true);
            }
        }
        if (!outcome.animCues.isEmpty()) {
            for (FolioPlayAnim.Cue cue : outcome.animCues) {
                dispatchFolioAnim(cue);
            }
        }
        if (outcome.damagedMask != 0) {
            for (int i = 0; i < 4; i++) {
                if ((outcome.damagedMask & (1 << i)) != 0 && maidSeat(i)) {
                    mood(i, false);
                }
            }
        }
        playFolioSound(outcome.soundCue);
        emitFolioVoice(folios.selectStepVoice(outcome, folioRealMaidMask(), server.getTime(), RANDOM), server.getTime());
        if (outcome.finished) {
            virtualAiMask = 0;
            FolioSyncSnapshot.PublicView summary = folios.publicSnapshot();
            if (summary != null) {
                io.github.hiroaaaa.ballsports.folios.GameMode.Result res = summary.result();
                for (int i = 0; i < 4; i++) {
                    if (!maidSeat(i)) continue;
                    int team = summary.seats[i].team;
                    boolean win = (res == io.github.hiroaaaa.ballsports.folios.GameMode.Result.RED && team == 0)
                            || (res == io.github.hiroaaaa.ballsports.folios.GameMode.Result.BLUE && team == 1);
                    mood(i, win);
                }
            }
        }
        sync();
    }

    private void playFolioSound(int cue) {
        switch (cue) {
            case FolioTableSession.SOUND_CARD:
                sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.50F, 1.22F);
                break;
            case FolioTableSession.SOUND_DAMAGE:
                sound(SoundEvents.ITEM_SHIELD_BLOCK, 0.50F, 0.92F);
                break;
            case FolioTableSession.SOUND_HEAL:
                sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.45F, 1.35F);
                break;
            case FolioTableSession.SOUND_SKILL:
                sound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.55F, 1.15F);
                break;
            case FolioTableSession.SOUND_CRAFT:
                sound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.50F, 1.45F);
                break;
            case FolioTableSession.SOUND_DIMENSION:
                sound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 0.55F, 0.85F);
                break;
            case FolioTableSession.SOUND_VICTORY:
                if (rules.soundRadius(3) > 0) {
                    broadcast(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 0.55F, 1.20F, rules.soundRadius(3));
                }
                break;
            case FolioTableSession.SOUND_EXPLODE:
                sound(SoundEvents.ENTITY_GENERIC_EXPLODE, 0.42F, 1.28F);
                break;
            case FolioTableSession.SOUND_EQUIP:
                sound(SoundEvents.ITEM_ARMOR_EQUIP_DIAMOND, 0.52F, 1.12F);
                break;
            case FolioTableSession.SOUND_LIGHTNING:
                sound(SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.36F, 1.35F);
                break;
            case FolioTableSession.SOUND_SONIC:
                sound(SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 0.38F, 1.25F);
                break;
            case FolioTableSession.SOUND_ROD:
                sound(SoundEvents.ENTITY_FISHING_BOBBER_THROW, 0.55F, 1.18F);
                break;
            case FolioTableSession.SOUND_TOTEM:
                sound(SoundEvents.ITEM_TOTEM_USE, 0.48F, 1.05F);
                break;
            case FolioTableSession.SOUND_TELEPORT:
                sound(SoundEvents.ENTITY_ENDERMAN_TELEPORT, 0.45F, 1.08F);
                break;
            case FolioTableSession.SOUND_ENCHANT:
                sound(SoundEvents.BLOCK_ENCHANTMENT_TABLE_USE, 0.48F, 1.15F);
                break;
            case FolioTableSession.SOUND_CREEPER_CHARGE:
                sound(SoundEvents.ENTITY_CREEPER_PRIMED, 0.42F, 1.25F);
                break;
            case FolioTableSession.SOUND_WEATHER:
                sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.42F, 1.10F);
                break;
            default:
                break;
        }
    }

    private void dispatchFolioAnim(FolioPlayAnim.Cue cue) {
        if (!(world instanceof ServerWorld) || cue == null) return;
        ServerWorld server = (ServerWorld) world;
        Vec3d center = Vec3d.ofCenter(pos);
        for (ServerPlayerEntity p : server.getPlayers()) {
            if (p == null || p.isDisconnected() || p.squaredDistanceTo(center) > 48.0D * 48.0D) continue;
            BallSportsServices.PLATFORM.sendToPlayer(p, FOLIO_ANIM, buf -> {
                buf.writeBlockPos(pos);
                buf.writeVarInt(cue.seq);
                buf.writeByte(cue.style.ordinal());
                buf.writeByte(cue.actorSeat);
                buf.writeByte(cue.targetSeat);
                buf.writeByte(cue.targetMask);
                buf.writeByte(cue.cardKindIndex);
                buf.writeByte(cue.cardOreIndex);
                buf.writeByte(cue.skillKindOrdinal);
            });
        }
    }

    public boolean isSpectating(UUID id) { return spectators.contains(id); }
    public int spectatorCount() { return spectators.count(); }

    void enterSpectate(ServerPlayerEntity player) {
        if (player == null || !player.isAlive() || player.isSpectator() || recover || !(world instanceof ServerWorld)) {
            return;
        }
        UUID id = player.getUuid();
        if (seat(id) >= 0) {
            return;
        }
        if (!playing) {
            notice(player, "spectate_not_running");
            return;
        }
        if (player.getVehicle() != null) {
            notice(player, "spectate_already_seated");
            return;
        }
        java.lang.ref.WeakReference<CardTableBlockEntity> prevRef = ACTIVE_SPECTATORS.get(id);
        CardTableBlockEntity prev = prevRef == null ? null : prevRef.get();
        if (prev != null && prev != this && !prev.isRemoved()) {
            prev.leaveSpectate(player, CardTableSpectators.REASON_SWITCHED);
        }
        if (!spectators.contains(id)) {
            if (!spectators.add(id, false, true)) return;
        }
        ACTIVE_SPECTATORS.put(id, new java.lang.ref.WeakReference<CardTableBlockEntity>(this));
        watchers.remove(player);
        // Strictly clear any stale private/open-hand caches on the spectator client before syncing public view.
        sendPacket(player, new int[0]);
        BallSportsServices.PLATFORM.sendToPlayer(player, FOLIO_VIEW, buf -> {
            buf.writeBlockPos(pos);
            buf.writeInt(revision);
            buf.writeIntArray(new int[0]);
        });
        Packet<ClientPlayPacketListener> pkt = toUpdatePacket();
        if (pkt != null && player.networkHandler != null) {
            player.networkHandler.sendPacket(pkt);
        }
        sendSpectateState(player, true, CardTableSpectators.REASON_ENTER);
    }

    void leaveSpectate(ServerPlayerEntity player, int reason) {
        if (player == null) return;
        UUID id = player.getUuid();
        boolean was = spectators.remove(id);
        clearGlobalSpectatorRef(id);
        if (was && !player.isDisconnected()) {
            sendSpectateState(player, false, reason);
        }
    }

    private void removeSpectatorById(UUID id, int reason) {
        if (id == null) return;
        boolean was = spectators.remove(id);
        clearGlobalSpectatorRef(id);
        if (was && world instanceof ServerWorld) {
            ServerPlayerEntity p = world.getServer().getPlayerManager().getPlayer(id);
            if (p != null && !p.isDisconnected()) {
                sendSpectateState(p, false, reason);
            }
        }
    }

    private void clearAllSpectators(int reason) {
        List<UUID> removed = spectators.clearAll();
        if (removed.isEmpty()) return;
        ServerWorld sw = world instanceof ServerWorld ? (ServerWorld) world : null;
        for (int i = 0; i < removed.size(); i++) {
            UUID id = removed.get(i);
            clearGlobalSpectatorRef(id);
            if (sw != null) {
                ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(id);
                if (p != null && !p.isDisconnected()) {
                    sendSpectateState(p, false, reason);
                }
            }
        }
    }

    private void clearGlobalSpectatorRef(UUID id) {
        java.lang.ref.WeakReference<CardTableBlockEntity> ref = ACTIVE_SPECTATORS.get(id);
        if (ref != null && (ref.get() == null || ref.get() == this)) {
            ACTIVE_SPECTATORS.remove(id, ref);
        }
    }

    private void sendSpectateState(ServerPlayerEntity player, boolean active, int reason) {
        BallSportsServices.PLATFORM.sendToPlayer(player, SPECTATE, buf -> {
            buf.writeBlockPos(pos);
            buf.writeBoolean(active);
            buf.writeByte(reason);
        });
    }

    private boolean hasFinishedSummary() {
        if (folios != null) return folios.hasSummary();
        if (party != null) return party.phase == StarlightParty.WON;
        if (mono != null) return mono.phase == Monopoly.WON;
        if (air != null) return air.phase == AirGame.WON;
        return round != null && round.done();
    }

    private void tickSpectators(ServerWorld server, long now) {
        if (spectators.isEmpty()) return;
        List<UUID> list = spectators.snapshot();
        for (int i = 0; i < list.size(); i++) {
            UUID id = list.get(i);
            ServerPlayerEntity p = server.getServer().getPlayerManager().getPlayer(id);
            if (p == null || p.isDisconnected()) {
                spectators.remove(id);
                clearGlobalSpectatorRef(id);
                continue;
            }
            if (!p.isAlive() || p.isSpectator() || p.getWorld() != server || p.getVehicle() != null
                    || seat(id) >= 0 || !CardTableSpectators.isWithinRange(p.squaredDistanceTo(Vec3d.ofCenter(pos)))) {
                leaveSpectate(p, CardTableSpectators.REASON_OUT_OF_RANGE);
            }
        }
        if (spectators.isEmpty()) return;
        if (playing) {
            spectators.onMatchActive();
        } else if (!hasFinishedSummary()) {
            clearAllSpectators(CardTableSpectators.REASON_TABLE_RESET);
        } else {
            spectators.onMatchFinished(now);
            if (spectators.shouldAutoClearAfterResult(now)) {
                clearAllSpectators(CardTableSpectators.REASON_MATCH_ENDED);
            }
        }
    }

    private void sendFolioView(int seat) {
        if (folios == null || owners[seat] == null) return;
        ServerPlayerEntity player = online(seat);
        if (player == null || player.isDisconnected()) return;
        FolioSyncSnapshot.PrivateView pv = folios.privateSnapshotForSeat(seat);
        final int[] encoded = pv == null ? new int[0] : pv.encode();
        BallSportsServices.PLATFORM.sendToPlayer(player, FOLIO_VIEW, buf -> {
            buf.writeBlockPos(pos);
            buf.writeInt(revision);
            buf.writeIntArray(encoded);
        });
    }

    // Resolve the table's data classes during registration, before any chunk needs a seat or snapshot.
    // Keep this independent of the world, item registries, random deals and optional maid bridges.
    private static void prepareTableData() {
        new CardRules().layout();
        new CardSeats();
        new CardVault();
        new PokerReads();
        new CardSnapshot.Cache();
        new CardSnapshot.Spectators();
        new CardTableSpectators();
        new CardVoice.Tracker();
        new MaidNewVoice.Tracker();
        new CardVoiceSubtitle();
        new BoardHud.Feed();
        new PartyArena();
        new FolioTableSettings();
        new FolioTableSession();
        BoardCue.values();
    }

    public static void register() {
        prepareTableData();
        BallSportsServices.PLATFORM.registerC2S(ACTION, (server, player, buf) -> {
            BlockPos pos = buf.readBlockPos();
            int version = buf.readInt();
            int action = buf.readUnsignedByte();
            boolean direct = action == AIR_ACTION || action == ACTION_SET_GAME || action == ACTION_SET_SEATS
                    || action == ACTION_SET_DIFFICULTY || action == ACTION_SEAT_REMOVE;
            int value = direct ? buf.readUnsignedByte()
                    : action == ACTION_SEAT_OP ? ((buf.readUnsignedByte() << 8) | buf.readUnsignedByte())
                    : action >= 32 && action < 100 ? buf.readInt()
                    : action == 29 || action == 30 ? buf.readUnsignedByte() : 0;
            UUID maid = action == 29 ? buf.readUuid() : null;
            int[] indices = !direct && action >= 32 && action < 100 ? buf.readIntArray(40) : new int[0];
            server.execute(() -> {
                World w = player.getWorld();
                if (!player.isAlive() || player.isSpectator() || !w.isChunkLoaded(pos)) return;
                if (action != ACTION_SPECTATE_LEAVE
                        && player.squaredDistanceTo(pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5) > 64) return;
                BlockEntity be = w.getBlockEntity(pos);
                if (be instanceof CardTableBlockEntity) {
                    CardTableBlockEntity table=(CardTableBlockEntity)be;
                    table.protect(() -> {
                        if (action == ACTION_SPECTATE_LEAVE) {
                            table.leaveSpectate(player, CardTableSpectators.REASON_LEFT);
                            return;
                        }
                        if (table.isSpectating(player.getUuid())) {
                            table.notice(player, "spectate_readonly");
                            return;
                        }
                        if (action>=28 && action<=31) {
                            if (!table.recover && (action==28 || version==table.revision))
                                table.manage(player,action,value,maid);
                            else table.notice(player,"invalid");
                        } else table.act(player,version,action,value,indices);
                    });
                }
            });
        });
        BallSportsServices.PLATFORM.registerC2S(FOLIO_ACTION, (server, player, buf) -> {
            BlockPos pos = buf.readBlockPos();
            int expectedStateSeq = buf.readInt();
            int kindOrd = buf.readUnsignedByte();
            int card = buf.readVarInt();
            int target = buf.readVarInt();
            int other = buf.readVarInt();
            int option = buf.readVarInt();
            server.execute(() -> {
                World w = player.getWorld();
                if (!player.isAlive() || player.isSpectator() || !w.isChunkLoaded(pos)
                        || player.squaredDistanceTo(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) > 64) return;
                BlockEntity be = w.getBlockEntity(pos);
                if (!(be instanceof CardTableBlockEntity)) return;
                CardTableBlockEntity table = (CardTableBlockEntity) be;
                table.protect(() -> {
                    if (table.folios == null || !table.folios.active() || table.pause.paused()) return;
                    if (table.isSpectating(player.getUuid())) {
                        table.notice(player, "spectate_readonly");
                        return;
                    }
                    int s = table.seat(player.getUuid());
                    if (s < 0 || !table.mounted(player)) return;
                    // Validate against match-scoped stateSeq (NOT table.revision, which bumps on unrelated seat refreshes).
                    if (table.folios.stateSeq() != expectedStateSeq) {
                        table.sendFolioView(s);
                        return;
                    }
                    int aiMask = table.folioAiMask();
                    if (kindOrd == FOLIO_KIND_DRAFT) {
                        io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait[] traits =
                                io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait.values();
                        if (option < 0 || option >= traits.length) {
                            table.sendFolioView(s);
                            return;
                        }
                        FolioTableSession.StepOutcome outcome = table.folios.submitDraft(
                                s, traits[option], w.getTime(), false, aiMask);
                        if (outcome.changed) {
                            table.handleFolioOutcome(outcome);
                        } else {
                            table.sendFolioView(s);
                        }
                        return;
                    }
                    io.github.hiroaaaa.ballsports.folios.Action.Kind[] kinds =
                            io.github.hiroaaaa.ballsports.folios.Action.Kind.values();
                    if (kindOrd < 0 || kindOrd >= kinds.length) return;
                    io.github.hiroaaaa.ballsports.folios.Action move =
                            new io.github.hiroaaaa.ballsports.folios.Action(kinds[kindOrd], s, card, target, other, option);
                    FolioTableSession.StepOutcome outcome = table.folios.submitHuman(
                            s, move, w.getTime(), false, aiMask);
                    if (outcome.changed) {
                        table.handleFolioOutcome(outcome);
                    } else {
                        table.notice(player, "invalid");
                        table.sendFolioView(s);
                    }
                });
            });
        });
    }

    public int revision() { return revision; }
    public boolean locked() { return locked; }
    public boolean playing() { return playing; }
    public UUID occupant(int index) { return maids[index] != null ? maids[index] : owners[index]; }
    public boolean maidSeat(int index) { return maids[index] != null; }
    public boolean virtualAiSeat(int index) { return index >= 0 && index < 8 && (virtualAiMask & (1 << index)) != 0 && owners[index] == null && maids[index] == null; }
    public boolean lastRoundVirtualAiSeat(int index) { return index >= 0 && index < 8 && (lastRoundVirtualAiMask & (1 << index)) != 0; }
    public boolean aiSeat(int index) { return maidSeat(index) || virtualAiSeat(index); }
    public boolean hasSeatParticipant(int index) { return occupant(index) != null || virtualAiSeat(index); }
    public int virtualAiMask() { return virtualAiMask; }
    public boolean canStartWithVirtualAi() { return !playing && !recover && progress(0) >= 1 && CardSeats.canStartWithVirtualAi(rules, owners, maids, ready); }

    private final int[] tiers=new int[8],itemNet=new int[8];
    public int itemNet(int i) { return i<0?0:itemNet[i]; }
    private final String[] names=new String[8];
    private long thinkAt,catchAt,jumpAt;
    private int catcher=-1,jumper=-1;

    public String maidName(int seat) { return names[seat]==null?"":names[seat]; }
    public int tier(int seat) { return tiers[seat]; }
    public int seatedHumanCount() { return CardSeats.countSeatedHumans(owners,rules.seats()); }
    public int seatedMaidCount() { return CardSeats.countSeatedMaids(owners,maids,rules.seats()); }
    public int emptySeatCount() { return CardSeats.countEmptySeats(owners,maids,rules.seats()); }
    public boolean isFullAllMaids() { return CardSeats.isFullAllMaids(rules,owners,maids); }
    public boolean canStartAllMaids() { return CardSeats.canStartAllMaids(rules,owners,maids); }
    public boolean canManageAsSpectator(UUID id) {
        return id!=null && seat(id)<0 && seatState.canSpectatorControl(id,-1,owners,rules.seats());
    }
    public boolean allMaids() {
        return canStartAllMaids();
    }

    private int forfeited;
    private long pickupTick=-100;
    private int pickupSeat, pickupCount;

    public double pickupAge(float partial) {
        return world.getTime()-pickupTick+partial;
    }

    public int pickups(int seat) {
        return pickupSeat==-1 || pickupSeat==seat ? pickupCount : 0;
    }

    private void pickup(int seat,int count) {
        pickupTick=world.getTime();
        pickupSeat=seat;
        pickupCount=count;
    }

    private long gestureTick=-100;
    private int gestureSeat=-1;
    private boolean throwing;

    public double thinking(int seat,float partial) {
        if (board() && playing) {
            int actor = folios != null ? (foliosPublic != null ? foliosPublic.actorSeat : folios.actorSeat())
                    : party != null ? party.turn
                    : mono != null ? mono.turn
                    : air != null ? air.turn : -1;
            return seat == actor ? 1 : 0;
        }
        return playing && aiSeat(seat) && publicView!=null && publicView.turn==seat
                ? Math.max(0,thinkAt-world.getTime()-partial):0;
    }

    public double flight(int seat,float partial) {
        if (seat!=gestureSeat || !throwing) return 0;
        return CardDisplay.handWeight(false,world.getTime()-gestureTick+partial);
    }

    public float gesture(int seat,float partial,boolean play) {
        if (seat!=gestureSeat || throwing!=play) return 0;
        double t=(world.getTime()-gestureTick+partial)/(play?9:5);
        return t>=0 && t<1?(float)Math.sin(Math.PI*t):0;
    }

    private void gesture(int seat,boolean play) {
        gestureTick=world.getTime();
        gestureSeat=seat;
        throwing=play;
        if (!play) sound(SoundEvents.ITEM_BOOK_PAGE_TURN,.22f,1.7f);
    }

    private CardBindings budget() { return CardBindings.get(world.getServer().getOverworld()); }
    private long clock() { return world.getServer().getOverworld().getTime(); }

    private boolean safe(ItemStack item) {
        return !item.isEmpty() && CardVault.safe(net.minecraft.registry.Registries.ITEM.getId(item.getItem()).toString(),
                item.hasNbt());
    }

    private void release(int i) {
        UUID id=occupant(i);
        Entity rider=id==null?null:((ServerWorld)world).getEntity(id);
        if (rider!=null && mounted(rider)) CardSeatEntity.release(rider);
    }

    /** Seat index of a seated human or maid, or -1 when the id holds no seat. */
    public int seatOf(UUID id) {
        return CardSeats.seatOf(id,owners,maids,rules.seats());
    }

    private final String[] playerNames = new String[8];

    private boolean updatePause(boolean tick) {
        if (!playing) return false;
        long now = world.getTime();
        int missing = io.github.hiroaaaa.ballsports.core.util.TablePause.missing(owners, rules.seats(), i -> true, i -> {
            ServerPlayerEntity p = online(i);
            return mounted(p) && !p.isRemoved() && !p.isDisconnected();
        });
        long elapsed = pause.update(missing, now, playerNames);
        if (elapsed >= 0) {
            if (elapsed > 0) {
                if (deadline > 0) deadline += elapsed;
                if (thinkAt > 0) thinkAt += elapsed;
                if (catchAt > 0) catchAt += elapsed;
                if (jumpAt > 0) jumpAt += elapsed;
                if (gestureTick >= 0) gestureTick += elapsed;
                if (pickupTick >= 0) pickupTick += elapsed;
                if (air != null) air.since += elapsed;
                if (mono != null) {
                    mono.since += elapsed;
                    mono.changed += elapsed;
                    lastChange += elapsed;
                }
                if (folios != null) folios.shiftPause(elapsed);
            }
            if (!pause.paused()) reconcileMaidSeats((ServerWorld) world);
            sync();
        }
        if (elapsed >= 0 || tick && pause.paused() && now % 40 == 0) {
            for (int i = 0; i < rules.seats(); i++)
                io.github.hiroaaaa.ballsports.core.util.TablePauseNotice.show(online(i), pause);
        }
        return pause.paused();
    }

    void onOccupantDismounted(UUID id) {
        int seat=seatOf(id);
        if (seat<0 || !id.equals(owners[seat])) return;
        if (playing) { updatePause(false); return; }
        if (party!=null) party.clear();
        if (mono!=null) mono.clear();
        if (air!=null) air.clear();
        if (folios!=null) folios.clearLive();
        foliosPublic=null;
        foliosPrivate=null;
        owners[seat]=null;
        ready&=~(1<<seat);
        itemNet[seat]=0;
        syncHost(true);
        cancel();
    }

    private boolean sanitizeSeats() {
        if (playing) return false;
        boolean changed=false;
        Vec3d center=Vec3d.ofCenter(pos);
        for (int i=0;i<rules.seats();i++) {
            UUID id=owners[i];
            if (id==null) continue;
            ServerPlayerEntity p=world.getServer().getPlayerManager().getPlayer(id);
            boolean unreachable=p==null || p.isRemoved() || p.isDisconnected() || !p.isAlive()
                    || p.isSpectator() || p.getWorld()!=world;
            boolean detached=!mounted(p) || p.squaredDistanceTo(center)>SEAT_REACH*SEAT_REACH;
            if (!unreachable && !detached) continue;
            int refund=vault.refundOne(id);
            if (refund>0) deliver(Collections.singletonMap(id,refund));
            owners[i]=null;
            ready&=~(1<<i);
            itemNet[i]=0;
            changed=true;
        }
        return changed;
    }

    private boolean mounted(Entity rider) {
        return rider!=null && rider.getVehicle() instanceof CardSeatEntity
                && ((CardSeatEntity)rider.getVehicle()).center().equals(pos);
    }

    private void stopTable() {
        clearAllSpectators(CardTableSpectators.REASON_TABLE_RESET);
        pause.reset();
        if (party!=null) party.clear();
        if (mono!=null) mono.clear();
        if (air!=null) air.clear();
        if (folios!=null) folios.clearLive();
        oldParty=null;
        oldMono=null;
        oldAir=null;
        oldFolios=null;
        foliosPublic=null;
        foliosPrivate=null;
        cues.clear();
        monoSounds.clear();
        feed.entries.clear();
        lastPhase=-1;
        lastChange=-100;
        lastItem=lastRound=lastDoubles=0;
        lastMonoDiceFx=lastMonoCardFx=-100;
        lastMonoStep=-1;
        pokerReads=new PokerReads();
        virtualAiMask=0;
        lastRoundVirtualAiMask=0;
        seatState.releaseAll(owners,maids,bindings(),pos,this::release,
                id -> BilliardsMaidBridge.tryReleaseMaidMovement((ServerWorld)world,id));
        if (board()) Arrays.fill(owners,null);
        Map<UUID,Integer> claims=vault.interrupt(budget(),clock(),owners);
        voiceTracker.reset();
        boardVoiceTracker.reset();
        voiceSubtitle.clear();
        ready=absent=forfeited=0;
        round=null;
        Arrays.fill(itemNet,0);
        Arrays.fill(tiers,0);
        Arrays.fill(names,"");
        deadline=idle=thinkAt=catchAt=jumpAt=0;
        resultAt=morphStartTick=-1;
        gestureTick=pickupTick=-100;
        gestureSeat=pickupSeat=catcher=jumper=-1;
        pickupCount=0;
        throwing=false;
        shoe.clear();
        deliver(claims);
    }

    Vec3d chair(int i,double extra) {
        Direction front=getCachedState().get(Properties.HORIZONTAL_FACING);
        double t=progress(0);
        double angle=fromPreset.seatAngle(rules.layout(),i,fromSeatCount,rules.seats(),t);
        double r=fromPreset.seatRadius(rules.layout(),angle,t)+extra;
        angle+=Math.atan2(front.getOffsetX(),-front.getOffsetZ());
        return Vec3d.ofBottomCenter(pos).add(r*Math.sin(angle),extra==0?.57:0,-r*Math.cos(angle));
    }

    public Vec3d stand(UUID id) {
        for (int i=0;i<rules.seats();i++) if (id.equals(maids[i])) {
            return chair(i,.94);
        }
        return null;
    }

    public Vec3d chairPos(UUID id) {
        for (int i=0;i<rules.seats();i++) if (id.equals(maids[i])) {
            return chair(i,0);
        }
        return null;
    }

    /** Ensures every logically bound maid within SEAT_REACH is mounted onto her CardSeatEntity. */
    private final int[] missingMaidChecks = new int[8];

    private boolean onChair(Entity maid, int i) {
        return mounted(maid) && maid.getVehicle().squaredDistanceTo(chair(i,0)) < 0.01;
    }

    private void reconcileMaidSeats(ServerWorld server) {
        if (server==null || progress(0)<1) return;
        boolean occupied = false;
        for (int i=0; i<rules.seats(); i++) occupied |= maids[i]!=null;
        if (!occupied) return;
        Vec3d center=Vec3d.ofCenter(pos);
        for (int i=0;i<rules.seats();i++) {
            UUID maidId=maids[i];
            if (maidId==null || owners[i]!=null) continue;
            Entity maid=server.getEntity(maidId);
            if (!LoadedArea.seat(server,maid,chair(i,0))) continue;
            boolean alive=maid!=null && maid.isAlive() && !maid.isRemoved();
            double distSq=alive?maid.squaredDistanceTo(center):Double.MAX_VALUE;
            if (!alive || distSq > SEAT_REACH*SEAT_REACH) {
                if (++missingMaidChecks[i] >= 10) {
                    missingMaidChecks[i]=0;
                    dropUnavailable(server,i,maid);
                    return;
                }
                continue;
            }
            missingMaidChecks[i]=0;
            if (!SeatSpace.clear(maid,pos,chair(i,0))) {
                dropUnavailable(server,i,maid);
                return;
            }
            if (CardSeats.shouldMountBoundMaid(maidId,alive,mounted(maid),distSq,SEAT_REACH)) {
                if (CardSeatEntity.mount(this,i,maid)) {
                    sync();
                } else {
                    dropUnavailable(server,i,maid);
                    return;
                }
            } else if (alive && mounted(maid)) {
                CardSeatEntity.relocate(this,i,maid);
            }
        }
    }

    private boolean canMoveMaid(int from,int to) {
        if (owners[from]!=null) return LoadedArea.seat(world,((ServerWorld)world).getEntity(owners[from]),chair(to,0));
        if (maids[from]==null) return true;
        Entity maid=((ServerWorld)world).getEntity(maids[from]);
        return maid!=null && SeatSpace.clear(maid,pos,chair(to,0));
    }

    private void dropUnavailable(ServerWorld server,int seat,Entity maid) {
        UUID id=maids[seat];
        release(seat);
        bindings().remove(pos,id);
        BilliardsMaidBridge.tryReleaseMaidMovement(server,id);
        ready=CardSeats.clearMaidSeatSlot(maids,tiers,names,itemNet,ready,seat);
        if (playing) stopTable();
        else sync();
        SeatSpace.blocked(server,pos,maid);
    }

    private CardBindings bindings() { return CardBindings.get((ServerWorld)world); }

    public boolean blocksMining(boolean creative) { return vault.blocksMining(creative); }

    public boolean hasCommittedStake(UUID player) {
        return vault.committed() && vault.contains(player);
    }

    void broken() {
        stopTable();
    }

    private boolean refreshSeats() {
        ServerWorld server=(ServerWorld)world;
        CardBindings state=bindings();
        boolean changed=state.refresh(pos,maids,rules.seats());
        for (int i=0;i<rules.seats();i++) if (maidSeat(i)) {
            UUID id=maids[i];
            Entity entity=server.getEntity(id);
            if (entity==null || entity.isRemoved()) continue;
            MaidBindStatus status=BilliardsMaidBridge.tryCheckMaidStatus(server,id);
            if (owners[i]!=null || status==MaidBindStatus.INVALID_OR_DEAD || status==MaidBindStatus.WRONG_TASK) {
                state.remove(pos,id);
                maids[i]=null;
                changed=true;
                continue;
            }
            int tier=MaidSpeech.difficulty(entity);
            String name=entity.getDisplayName().getString();
            changed|=tiers[i]!=tier || !name.equals(names[i]);
            tiers[i]=tier;
            names[i]=name;
        }
        return changed;
    }

    private void notice(ServerPlayerEntity player,String key) {
        player.sendMessage(Text.translatable("card.ballsports."+key),true);
    }

    private void manage(ServerPlayerEntity player,int action,int seat,UUID id) {
        ServerWorld server=(ServerWorld)world;
        if (updatePause(false)) return;
        if (refreshSeats()) sync();
        if (action==28) {
            List<NearbyMaidInfo> nearby=new ArrayList<>(BilliardsMaidBridge.tryFindNearbyTamedMaids(server,pos,12,player));
            nearby.removeIf(info->{
                Entity e=server.getEntity(info.uuid);
                return e==null || e.hasVehicle() || e.squaredDistanceTo(Vec3d.ofCenter(pos))>144
                        || BilliardsMaidBridge.tryCheckMaidStatus(server,info.uuid)!=MaidBindStatus.VALID;
            });
            if (nearby.isEmpty()) notice(player,"task");
            else {
                int free=0;
                for (int i=0;i<rules.seats();i++) if (occupant(i)==null) free++;
                if (free==0) notice(player,"full");
            }
            BallSportsServices.PLATFORM.sendToPlayer(player,ROSTER,buf->{
                buf.writeBlockPos(pos);
                buf.writeVarInt(Math.min(nearby.size(),128));
                for (int i=0;i<Math.min(nearby.size(),128);i++) {
                    NearbyMaidInfo info=nearby.get(i);
                    buf.writeUuid(info.uuid);
                    buf.writeString(info.name);
                    buf.writeByte(MaidSpeech.difficulty(server.getEntity(info.uuid)));
                }
            });
            return;
        }
        if (action==31) {
            if (board()) return;
            if (!playing && seatedHumanCount()==0 && progress(0)>=1) start(player);
            return;
        }
        if (playing || seat<0 || seat>=rules.seats()) return;
        CardBindings state=bindings();
        if (action==30) {
            UUID current=maids[seat];
            if (current==null) return;
            if (!player.isCreative() && !state.mayRelease(current,player.getUuid())
                    && BilliardsMaidBridge.tryResolveBindableMaid(server,current,player)==null) {
                notice(player,"owner");
                return;
            }
            release(seat);
            state.remove(pos,current);
            BilliardsMaidBridge.tryReleaseMaidMovement(server,current);
            ready=CardSeats.clearMaidSeatSlot(maids,tiers,names,itemNet,ready,seat);
        } else {
            if (!canConfigureTable(player, seat(player.getUuid()))) {
                notice(player, "no_stop");
                return;
            }
            Entity entity=server.getEntity(id);
            if (entity==null || entity.hasVehicle() || entity.squaredDistanceTo(Vec3d.ofCenter(pos))>144
                    || BilliardsMaidBridge.tryResolveBindableMaid(server,id,player)==null
                    || BilliardsMaidBridge.tryCheckMaidStatus(server,id)!=MaidBindStatus.VALID) {
                notice(player,"task");
                return;
            }
            if (progress(0)<1 || !SeatSpace.clear(entity,pos,chair(seat,0))) {
                player.sendMessage(Text.translatable(SeatSpace.BLOCKED),true);
                return;
            }
            if (owners[seat]!=null || !state.bind(pos,seat,id,player.getUuid())) {
                notice(player,"full");
                return;
            }
        }
        refreshSeats();
        reconcileMaidSeats(server);
        sync();
    }
    public Text stakeName() { return stake.getName(); }
    public CardLayout fromPreset() { return fromPreset; }
    public int fromSeatCount() { return fromSeatCount; }
    public double progress(float partial) {
        if (swapping && world!=null) return BoardMotion.swap(morphStartTick,world.getTime(),partial);
        return world == null ? 1 : CardLayout.progress(morphStartTick, world.getTime(), partial);
    }

    private boolean canConfigureTable(ServerPlayerEntity player, int seat) {
        if (player == null) return false;
        if (player.hasPermissionLevel(2) || player.isCreative()) return true;
        if (seatedHumanCount() == 0) return true;
        return seat >= 0 && (isHost(player.getUuid()) || host() == null);
    }

    private boolean syncHost(boolean notifyTransfer) {
        CardSeats.Transfer transfer=seatState.reconcile(owners,rules.seats(),playing?absent:0);
        if (notifyTransfer && transfer.changed && transfer.previous!=null && transfer.current!=null
                && world instanceof ServerWorld) {
            ServerPlayerEntity nextHost=world.getServer().getPlayerManager().getPlayer(transfer.current);
            Text name=nextHost!=null?nextHost.getName():Text.literal("Player");
            for (int i=0;i<rules.seats();i++) {
                ServerPlayerEntity p=online(i);
                if (p!=null) p.sendMessage(Text.translatable("card.ballsports.host_changed",name),false);
            }
        }
        return transfer.changed;
    }

    public TableSeatPicker.Result resolveJoinSeat(Vec3d hit, Vec3d playerPos) {
        int count = Math.max(1, rules.seats());
        double[] sx = new double[count];
        double[] sz = new double[count];
        boolean[] occ = new boolean[count];
        for (int i = 0; i < count; i++) {
            Vec3d c = chair(i, 0);
            sx[i] = c.x;
            sz[i] = c.z;
            occ[i] = occupant(i) != null;
        }
        Vec3d refHit = hit != null ? hit : Vec3d.ofCenter(pos);
        Vec3d refPlayer = playerPos != null ? playerPos : refHit;
        return CardSeats.resolveJoinSeat(
                refHit.x, refHit.z,
                pos.getX() + 0.5D, pos.getZ() + 0.5D,
                refPlayer.x, refPlayer.z,
                sx, sz, occ, 0.35D);
    }

    void join(ServerPlayerEntity player) { join(player,null); }

    void join(ServerPlayerEntity player,Vec3d hit) {
        if (recover || player.isSpectator() || !player.isAlive() || progress(0)<1) return;
        boolean changed=sanitizeSeats();
        if (!playing && (refreshSeats() || changed)) sync();
        int s=seat(player.getUuid());
        if (s>=0) {
            if (!CardSeatEntity.mount(this,s,player)) { notice(player,"seat_blocked"); return; }
            if (playing) {
                absent &= ~(1 << s);
                updatePause(false);
                sync();
            } else {
                seatState.recordJoin(player.getUuid());
                if (syncHost(false)) sync();
                else if (folios != null) sendFolioView(s);
                else sendView(s);
            }
            return;
        }
        if (playing) { notice(player,"round_running"); return; }
        TableSeatPicker.Result pick = resolveJoinSeat(hit, player.getPos());
        if (pick.status == TableSeatPicker.Status.SIT && pick.seatIndex >= 0) {
            if (!CardSeatEntity.mount(this, pick.seatIndex, player)) { notice(player,"seat_blocked"); return; }
            int nearest = pick.seatIndex;
            round=null;
            owners[nearest]=player.getUuid();
            seatState.recordJoin(player.getUuid());
            syncHost(false);
            idle=world.getTime()+2400;
            sync();
            return;
        }
        notice(player, pick.status == TableSeatPicker.Status.OCCUPIED ? "seat_occupied" : "full");
    }

    private ServerPlayerEntity online(int i) {
        if (owners[i]==null) return null;
        ServerPlayerEntity p=world.getServer().getPlayerManager().getPlayer(owners[i]);
        return p!=null && p.isAlive() && !p.isSpectator() && p.getWorld()==world
                && p.squaredDistanceTo(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<=36 ? p : null;
    }

    private int available(ServerPlayerEntity p) {
        if (p==null || p.isCreative()) return 0;
        int count=vault.amount(p.getUuid());
        for (int i=0;i<36;i++) {
            ItemStack stack=p.getInventory().getStack(i);
            if (ItemStack.canCombine(stake,stack)) count+=stack.getCount();
        }
        return count;
    }

    private boolean secure(int i,int chips) {
        if (!rules.wagering() || owners[i]==null) return true;
        UUID id=owners[i];
        int total=CardVault.exposure(chips,rules.multiplier()), left=total-vault.amount(id);
        if (left<=0) return true;
        ServerPlayerEntity player=online(i);
        if (available(player)<total) return false;
        if (vault.contains(id) ? !vault.increase(id,total) : !vault.deposit(id,total,rules.seats())) return false;
        for (int slot=0;slot<36 && left>0;slot++) {
            ItemStack stack=player.getInventory().getStack(slot);
            if (!ItemStack.canCombine(stake,stack)) continue;
            int count=Math.min(left,stack.getCount());
            stack.decrement(count);
            left-=count;
        }
        player.getInventory().markDirty();
        markDirty();
        return true;
    }

    private void protect(Runnable transition) {
        try {
            transition.run();
        } catch (RuntimeException failure) {
            BallSportsMod.LOGGER.error("Interrupted card round at {}",pos,failure);
            cancel();
        }
    }

    private void requestStop(ServerPlayerEntity player) {
        boolean boardActive=board() && (folios!=null?folios.hasSummary():party!=null?party.mask!=0:mono!=null?mono.mask!=0:air!=null && air.mask!=0);
        if (recover || !(playing || boardActive || round!=null || locked || virtualAiMask!=0)) return;
        UUID id=player.getUuid();
        int seat=seat(id);
        boolean admin=player.hasPermissionLevel(2);
        boolean wagerActive=vault.committed();
        int hostSeat=seatState.host()!=null ? seat(seatState.host()) : -1;
        boolean hostMounted=hostSeat>=0 && mounted(online(hostSeat));
        boolean reqMounted=seat>=0 && mounted(player);
        boolean allowed;
        if (admin) {
            allowed=true;
        } else if (wagerActive) {
            allowed=!pause.paused()
                    ? seatState.canStop(id,seat,true,owners,rules.seats(),player.isCreative())
                    : (isHost(id) && reqMounted);
        } else {
            allowed=seatState.canStop(id,seat,true,owners,rules.seats(),player.isCreative())
                    || (pause.paused() && !hostMounted && reqMounted);
        }
        if (!allowed) { notice(player,"no_stop"); return; }
        stopTable();
        for (ServerPlayerEntity nearby:((ServerWorld)world).getPlayers())
            if (nearby.squaredDistanceTo(Vec3d.ofCenter(pos))<256)
                nearby.sendMessage(Text.translatable(wagerActive ? "card.ballsports.forfeit" : "card.ballsports.stopped",player.getName()),false);
    }

    private void act(ServerPlayerEntity player,int version,int action,int value,int[] indices) {
        // Joining, leaving, and force-stopping must never be dropped by mid-round revision bumps.
        if (action==23) { join(player); return; }
        if (action==24 && playing) {
            if (seat(player.getUuid())>=0 && mounted(player)) player.stopRiding();
            return;
        }
        boolean paused=updatePause(false);
        if (action==19) { requestStop(player); return; }
        if (vault.committed() && (action==0 || action==ACTION_SET_GAME || action==ACTION_SET_SEATS
                || action==ACTION_SEAT_OP || action==ACTION_SEAT_REMOVE)) {
            notice(player,"locked_change");
            return;
        }
        if (paused) return;
        if (board() && action==24) { airAction(player,action,value); return; }
        if (revision!=version || recover || !playing && progress(0)<1) return;
        int s=seat(player.getUuid());
        if ((action==ACTION_SET_GAME && !rules.canChangeGame(playing || vault.playing()))
                || (action==ACTION_SET_SEATS && !rules.canSwitch(playing,locked))) {
            notice(player,"locked_change");
            return;
        }
        if (board() && action!=ACTION_SET_GAME && action!=ACTION_SET_SEATS && action!=ACTION_SEAT_OP && action!=ACTION_SEAT_REMOVE) { airAction(player,action,value); return; }
        if (action==AIR_ACTION) return;
        if (action==0) {
            action=ACTION_SET_GAME;
            value=(rules.game().ordinal()+1)%CardRules.Game.values().length;
        }
        if (action==ACTION_SET_DIFFICULTY) {
            if (playing && s<0 && !allMaids() && !player.hasPermissionLevel(2)) return;
            if (rules.selectMaidDifficulty(value)) sync();
            return;
        }
        if (action==ACTION_SEAT_OP) {
            int from=(value>>8)&255, to=value&255;
            CardSeats.OpResult op=seatState.validate(player.getUuid(),s,playing,rules.seats(),from,to,owners,maids);
            if (op!=CardSeats.OpResult.MOVED && op!=CardSeats.OpResult.SWAPPED) {
                if (op==CardSeats.OpResult.REJECT_PLAYING) notice(player,"seat_locked_playing");
                else if (op==CardSeats.OpResult.REJECT_OCCUPIED || op==CardSeats.OpResult.REJECT_NOT_HOST)
                    notice(player,"seat_occupied_denied");
                else notice(player,"invalid");
                return;
            }
            if (!canMoveMaid(from,to) || !canMoveMaid(to,from)) {
                player.sendMessage(Text.translatable(SeatSpace.BLOCKED),true);
                return;
            }
            CardSeats.swap(owners,from,to);
            CardSeats.swap(maids,from,to);
            CardSeats.swapInt(tiers,from,to);
            CardSeats.swap(names,from,to);
            CardSeats.swapInt(itemNet,from,to);
            if (folios!=null) folios.settings.swapSeatTraits(from,to);
            ready=CardSeats.swapBits(ready,from,to);
            bindings().swapSeats(pos,from,to);
            ServerWorld server=(ServerWorld)world;
            if (occupant(from)!=null) CardSeatEntity.mount(this,from,server.getEntity(occupant(from)));
            if (occupant(to)!=null) CardSeatEntity.mount(this,to,server.getEntity(occupant(to)));
            syncHost(false);
            round=null;
            sync();
            return;
        }
        if (action==ACTION_SEAT_REMOVE) {
            CardSeats.RemoveResult res=seatState.validateRemove(
                    player.getUuid(),s,playing,rules.seats(),value,owners,maids);
            if (res!=CardSeats.RemoveResult.REMOVED) return;
            ServerWorld server=(ServerWorld)world;
            if (owners[value]!=null) {
                UUID kickedId=owners[value];
                ServerPlayerEntity kicked=server.getServer().getPlayerManager().getPlayer(kickedId);
                Text kickedName=kicked!=null?kicked.getName():Text.translatable("card.ballsports.human");
                release(value);
                owners[value]=null;
                ready&=~(1<<value);
                itemNet[value]=0;
                int refunded=vault.refundOne(kickedId);
                syncHost(false);
                round=null;
                if (refunded>0) deliver(Collections.singletonMap(kickedId,refunded));
                else sync();
                if (kicked!=null) kicked.sendMessage(Text.translatable("card.ballsports.seat_removed_you",player.getName()),false);
                for (int i=0;i<rules.seats();i++) {
                    ServerPlayerEntity p=online(i);
                    if (p!=null) p.sendMessage(Text.translatable("card.ballsports.seat_removed_notice",kickedName),false);
                }
            } else if (maids[value]!=null) {
                UUID maidId=maids[value];
                String removedName=names[value];
                Entity maidEntity=server.getEntity(maidId);
                Text mName=removedName!=null && !removedName.isEmpty()?Text.literal(removedName)
                        :(maidEntity!=null?maidEntity.getDisplayName():Text.translatable("card.ballsports.maid_tag"));
                release(value);
                bindings().remove(pos,maidId);
                BilliardsMaidBridge.tryReleaseMaidMovement(server,maidId);
                ready=CardSeats.clearMaidSeatSlot(maids,tiers,names,itemNet,ready,value);
                refreshSeats();
                round=null;
                sync();
                for (int i=0;i<rules.seats();i++) {
                    ServerPlayerEntity p=online(i);
                    if (p!=null) p.sendMessage(Text.translatable("card.ballsports.seat_removed_notice",mName),false);
                }
            }
            return;
        }
        if (action==CardRules.SPEED || action==CardRules.SOUNDS || action==CardRules.VOICES) {
            if (playing && s<0 && !allMaids() && !player.hasPermissionLevel(2)) return;
            rules.cycle(action);
            if (action==CardRules.VOICES && !rules.voices()) voiceSubtitle.clear();
            if (playing && round!=null && action==CardRules.SPEED && maidSeat(round.actor()))
                thinkAt=deadline-600+rules.speed().delay(RANDOM);
            sync();
            return;
        }
        if (action==CardRules.SORT && playing && s>=0 && mounted(player)) {
            sound(SoundEvents.ITEM_BOOK_PAGE_TURN,.38f,.85f);
            return;
        }
        if (action==9 && playing && s>=0 && mounted(player) && world.getTime()-gestureTick>=(throwing?9:5)) {
            gesture(s,false);
            io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(this);
            return;
        }
        if (action==27 && s>=0 && !playing && !ready(s)) {
            for (int j=1;j<rules.seats();j++) {
                int target=(s+j)%rules.seats();
                if (occupant(target)!=null || !LoadedArea.seat(world,player,chair(target,0))) continue;
                owners[target]=owners[s];
                owners[s]=null;
                CardSeatEntity.relocate(this,target,player);
                syncHost(false);
                round=null;
                sync();
                break;
            }
            return;
        }
        if (action==24 && s>=0 && mounted(player)) {
            release(s);
            owners[s]=null;
            syncHost(true);
            cancel();
            return;
        }
        if (playing) {
            int code=action-32;
            if (round==null || s<0 || !mounted(player) || (absent & 1<<s)!=0 || code<0 || code>=CardRound.Action.values().length) return;
            CardRound.Action move=CardRound.Action.values()[code];
            CardVoiceRouter.Context ctx=CardVoiceRouter.Context.capture(round,s);
            CardVfx.Context vfxCtx=CardVfx.Context.capture(round,s,value);
            if (round.act(s,move,value,indices)) {
                if (round instanceof UnoRound && move==CardRound.Action.SHOUT) {
                    unoShoutedMask |= (1 << s);
                }
                changed(move!=CardRound.Action.SHOUT && move!=CardRound.Action.CATCH,ctx,vfxCtx);
            } else player.sendMessage(Text.translatable("card.ballsports.invalid"),true);
            return;
        }
        if (action==8 || action==25) {
            if (s<0) {
                join(player);
                s=seat(player.getUuid());
            }
            if (s<0) return;
            if (ready(s)) { cancel(); return; }
            if (!mounted(player)) return;
            if (rules.wagering() && !safe(stake) || !secure(s,1)) {
                player.sendMessage(Text.translatable("card.ballsports.deposit_failed"),true);
                return;
            }
            ready|=1<<s;
            idle=world.getTime()+2400;
            round=null;
            sync();
            return;
        }
        if (action==26 && s>=0 && ready(s) && (isHost(player.getUuid()) || host()==null)) { start(player); return; }
        if (locked && action!=ACTION_SET_GAME) return;
        if (!canConfigureTable(player, s)) return;
        if (action >= 10 && action <= 18) {
            ItemStack item = player.getInventory().getStack(action - 10);
            if (!safe(item)) { notice(player,"unsafe"); return; }
            stake = item.copyWithCount(1);
        } else if (action == CardRules.SPECTATORS || action <= 7 || action>=20 && action<=22 || action == ACTION_SET_GAME || action == ACTION_SET_SEATS) {
            boolean shapeChange = action <= 2 || action == ACTION_SET_GAME || action == ACTION_SET_SEATS;
            if (shapeChange && progress(0) < 1) return;
            if (shapeChange && s<0) {
                for (UUID id:owners) if (id!=null) return;
            }
            CardLayout old = rules.layout();
            int count = rules.seats();
            NbtCompound previous=new NbtCompound();
            if (shapeChange) rules.write(previous);
            if (action == ACTION_SET_GAME) {
                CardRules.Game[] games = CardRules.Game.values();
                if (value < 0 || value >= games.length) return;
                if (!rules.selectGame(games[value])) return;
            } else if (action == ACTION_SET_SEATS) {
                if (!rules.game().accepts(value)) return;
                if (value == rules.seats()) return;
                rules.resize(value);
            } else {
                rules.cycle(action);
            }
            if (shapeChange) {
                if (rules.seats()<count) {
                    int occupied=0;
                    for (int i=0;i<count;i++) if (occupant(i)!=null) occupied++;
                    if (occupied>rules.seats() && rules.game().board()) {
                        for (int i=count-1;i>=0 && occupied>rules.seats();i--) if (occupant(i)!=null) {
                            release(i);
                            if (maids[i]!=null) {
                                bindings().remove(pos,maids[i]);
                                BilliardsMaidBridge.tryReleaseMaidMovement((ServerWorld)world,maids[i]);
                                CardSeats.clearMaidSeatSlot(maids,tiers,names,itemNet,ready,i);
                            }
                            owners[i]=null;
                            occupied--;
                        }
                    }
                    if (occupied>rules.seats()) {
                        rules.read(previous);
                        notice(player,"full");
                        return;
                    }
                    for (int i=rules.seats();i<count;i++) if (occupant(i)!=null) {
                        bindings().compact(pos,owners,maids);
                        break;
                    }
                }
                // Only an accepted lobby switch cancels preparations.
                if (action==ACTION_SET_GAME && locked) cancel();
                swapping=action==ACTION_SET_GAME;
                if (swapping) updateBoard();
                else {
                    if (air!=null) air.clear();
                    if (party!=null) party.clear();
                    if (mono!=null) mono.clear();
                    if (folios!=null) folios.clearLive();
                }
                refreshSeats();
                syncHost(true);
                syncShapeState();
            }
            while (rules.multiplier() > stake.getMaxCount()) rules.cycle(7);
            if (shapeChange) {
                fromPreset = old;
                fromSeatCount = count;
                morphStartTick = world.getTime();
                world.playSound(null, pos, SoundEvents.BLOCK_BARREL_OPEN, SoundCategory.BLOCKS, .6f, 1.25f);
                ((ServerWorld) world).spawnParticles(ParticleTypes.WAX_ON, pos.getX()+.5, pos.getY()+1.1,
                        pos.getZ()+.5, 9, .8, .04, .8, .02);
            }
        } else return;
        round=null;
        sync();
    }

    private void cancel() {
        ready=0;
        virtualAiMask=0;
        round=null;
        voiceTracker.reset();
        if (vault.locked()) abortRound();
        else sync();
    }

    private void start(ServerPlayerEntity player) {
        if (rules.wagering() && !safe(stake)) { notice(player,"unsafe"); return; }
        int bound=seatedMaidCount();
        reconcileMaidSeats((ServerWorld)world);
        if (bound!=seatedMaidCount()) return;
        int count=0,humans=0;
        for (int i=0;i<rules.seats();i++) if (occupant(i)!=null) {
            if (maidSeat(i)) {
                if (!onChair(((ServerWorld)world).getEntity(maids[i]),i)) {
                    notice(player,"waiting");
                    return;
                }
                count++;
                continue;
            }
            humans++;
            if (!ready(i) || !mounted(online(i))) {
                player.sendMessage(Text.translatable("card.ballsports.waiting"),true);
                return;
            }
            count++;
        }
        boolean isBlackjack=rules.game()==CardRules.Game.BLACKJACK;
        int realMask=0;
        for (int i=0;i<rules.seats();i++) if (occupant(i)!=null) realMask|=(1<<i);
        int pendingVirtualAi=CardSeats.planVirtualAiFill(rules.game(),rules.seats(),owners,maids);
        int activeMask=isBlackjack ? (realMask | pendingVirtualAi) : -1;
        int activeSeatCount=rules.seats();
        int[] stacks=new int[activeSeatCount];
        for (int i=0;i<activeSeatCount;i++) {
            if (isBlackjack && (activeMask & (1<<i))==0) {
                stacks[i]=0;
                continue;
            }
            int available=rules.wagering() && owners[i]!=null?available(online(i))/rules.multiplier():64;
            stacks[i]=available*rules.multiplier()>=CardVault.exposure(64,rules.multiplier())?64:available;
            if (rules.wagering() && owners[i]!=null && available*rules.multiplier()<CardVault.exposure(CardRound.liability(rules,i),rules.multiplier())) {
                player.sendMessage(Text.translatable("card.ballsports.deposit_failed"),true);
                return;
            }
        }
        virtualAiMask=pendingVirtualAi;
        lastRoundVirtualAiMask=0;
        roundId=revision+1;
        round=CardRound.create(rules,RANDOM,dealer,stacks,activeMask);
        if (rules.game()==CardRules.Game.BLACKJACK && shoe.size()>104) {
            round.deck.clear();
            round.deck.addAll(shoe);
        }
        shoe.clear();
        for (int i=0;i<stacks.length;i++) if (!secure(i,round.reserve[i])) { cancel(); return; }
        if (!vault.start(rules.wagering()?humans:0)) { cancel(); return; }
        if (round instanceof PokerRound) {
            UUID[] ids=new UUID[stacks.length];
            for (int i=0;i<ids.length;i++) ids[i]=occupant(i);
            ((PokerRound)round).reads=pokerReads.seats(ids);
        } else pokerReads=new PokerReads();
        round.funding=this::secure;
        dealer=(dealer+1)%stacks.length;
        ready=absent=forfeited=0;
        changed(true,null,null);
    }

    private long lastSound=-100,resultAt=-1;

    private void sound(SoundEvent event,float volume,float pitch) {
        long now=world.getTime();
        int radius=rules.soundRadius(now-lastSound);
        if (radius==0) return;
        lastSound=now;
        broadcast(event,volume,pitch,radius);
    }
    private void broadcast(SoundEvent event,float volume,float pitch,int radius) {
        Vec3d center=Vec3d.ofCenter(pos);
        world.getServer().getPlayerManager().sendToAround(null,center.x,center.y,center.z,radius,
                world.getRegistryKey(),new PlaySoundS2CPacket(RegistryEntry.of(event),SoundCategory.BLOCKS,
                        center.x,center.y,center.z,volume,pitch,world.random.nextLong()));
    }

    private void actionFeedback() {
        CardRound.View v=round.view(-1);
        Action action=v.lastAction;
        int seat=v.lastSeat;
        if (action==null) return;
        if (maidSeat(seat)) {
            Entity maid=((ServerWorld)world).getEntity(maids[seat]);
            if (maid instanceof LivingEntity && mounted(maid)) {
                LivingEntity rider=(LivingEntity)maid;
                rider.swingHand(rider.getMainArm()==Arm.RIGHT?Hand.MAIN_HAND:Hand.OFF_HAND,true);
            }
        }
        if (action==Action.PLAY || action==Action.JUMP || aiSeat(seat) && (action==Action.CALL || action==Action.HIT
                || action==Action.RAISE || action==Action.ALL_IN)) gesture(seat,true);
        switch (action) {
            case PLAY:
                if (round instanceof LandlordRound && LandlordPlay.read(round.board).bomb())
                    sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(),.8f,.8f);
                else if (round instanceof UnoRound && v.board[0]>=52)
                    cue(BoardCue.HOME);
                else sound(SoundEvents.ITEM_BOOK_PAGE_TURN,.55f,1.28f);
                break;
            case SHOUT: case CATCH: sound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(),.45f,1.55f); break;
            case ALL_IN: sound(SoundEvents.BLOCK_AMETHYST_BLOCK_BREAK,.55f,1.35f); break;
            case BET:
                if (round instanceof DealerRound && seat==rules.seats()-1)
                    sound(SoundEvents.ITEM_BOOK_PAGE_TURN,.65f,1.1f);
                else sound(SoundEvents.BLOCK_AMETHYST_BLOCK_STEP,.55f,1.45f);
                break;
            case CALL: case RAISE: case DOUBLE_DOWN: case INSURE:
                sound(SoundEvents.BLOCK_AMETHYST_BLOCK_STEP,.55f,1.45f); break;
            case DRAW: case HIT: case SPLIT: sound(SoundEvents.ITEM_BOOK_PAGE_TURN,.45f,1.05f); break;
            default: sound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON,.32f,1.15f);
        }
    }

    private void playMaid(int seat,CardAi.Move move) {
        if (maidSeat(seat) && !onChair(((ServerWorld)world).getEntity(maids[seat]),seat)) return;
        Action action=move.action;
        CardVoiceRouter.Context ctx=CardVoiceRouter.Context.capture(round,seat);
        CardVfx.Context vfxCtx=CardVfx.Context.capture(round,seat,move.amount);
        if (!move.apply(round,seat)) throw new IllegalStateException("Rejected maid action "+action);
        changed(action!=Action.CATCH && action!=Action.SHOUT,ctx,vfxCtx);
    }

    private void emitVoice(CardVoiceRouter.Event event) {
        if (event==null || !rules.voices() || !(world instanceof ServerWorld)) return;
        ServerWorld server=(ServerWorld)world;
        if (event.seat<0 || event.seat>=rules.seats() || virtualAiSeat(event.seat)) return;
        UUID maidId=maids[event.seat];
        Entity maid=maidId==null?null:server.getEntity(maidId);
        if (maid==null || !maid.isAlive()) return;
        if (!voiceTracker.tryAcquire(event.voice,world.getTime())) return;
        List<UUID> seatedIds=new ArrayList<UUID>(rules.seats()+spectators.count());
        for (int i=0;i<rules.seats();i++) if (owners[i]!=null) seatedIds.add(owners[i]);
        seatedIds.addAll(spectators.snapshot());
        int baseCd=event.voice.priority()>=CardVoice.HIGH?CardVoice.HIGH_COOLDOWN_TICKS:CardVoice.NORMAL_COOLDOWN_TICKS;
        Set<UUID> allowed=io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency.selectRecipients(
                server,maid,seatedIds,CardVoice.HEARING_RADIUS,event.voice.priority(),baseCd);
        if (allowed.isEmpty()) return;
        CardVoice.playNativeForRecipients(server,maid,event.voice,CardVoice.HEARING_RADIUS,allowed);
        String speaker=maidName(event.seat);
        if (speaker.isEmpty()) speaker=io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter.maidDisplayName(maid);
        Vec3d center=Vec3d.ofCenter(pos);
        Map<UUID,Double> distMap=new HashMap<UUID,Double>();
        Map<UUID,ServerPlayerEntity> byUuid=new HashMap<UUID,ServerPlayerEntity>();
        for (ServerPlayerEntity p:server.getPlayers()) {
            if (!allowed.contains(p.getUuid())) continue;
            distMap.put(p.getUuid(),p.squaredDistanceTo(center));
            byUuid.put(p.getUuid(),p);
        }
        int speakerEntityId=maid.getId();
        for (UUID spectatorId:CardVoice.selectSpectatorRecipients(distMap,owners,rules.seats(),CardVoice.HEARING_RADIUS)) {
            if (spectators.contains(spectatorId)) continue;
            ServerPlayerEntity spectator=byUuid.get(spectatorId);
            if (spectator!=null && !spectator.isDisconnected()) {
                io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter.sendToPlayer(
                        spectator,speaker,event.voice.translationKey(),speakerEntityId,
                        io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter.KIND_SPECTATOR_CHAT,
                        "card.ballsports.voice_chat_prefix");
            }
        }
        int seq=++voiceSeq;
        String finalSpeaker=speaker;
        for (int i=0;i<rules.seats();i++) {
            ServerPlayerEntity seated=online(i);
            if (seated==null || !allowed.contains(seated.getUuid())) continue;
            BallSportsServices.PLATFORM.sendToPlayer(seated,VOICE,buf -> {
                buf.writeBlockPos(pos);
                buf.writeInt(seq);
                buf.writeByte(event.seat);
                buf.writeString(finalSpeaker);
                buf.writeByte(event.voice.ordinal());
                buf.writeInt(speakerEntityId);
            });
        }
        for (UUID specId:spectators.snapshot()) {
            ServerPlayerEntity specPlayer=byUuid.get(specId);
            if (specPlayer==null || specPlayer.isDisconnected() || !allowed.contains(specId)) continue;
            BallSportsServices.PLATFORM.sendToPlayer(specPlayer,VOICE,buf -> {
                buf.writeBlockPos(pos);
                buf.writeInt(seq);
                buf.writeByte(event.seat);
                buf.writeString(finalSpeaker);
                buf.writeByte(event.voice.ordinal());
                buf.writeInt(speakerEntityId);
            });
        }
    }

    private void emitVfx(List<CardVfx.Event> events) {
        if (events==null || events.isEmpty() || !(world instanceof ServerWorld)) return;
        ServerWorld server=(ServerWorld)world;
        Vec3d center=Vec3d.ofCenter(pos);
        double maxDistSq=CardVfx.SYNC_RADIUS*CardVfx.SYNC_RADIUS;
        List<ServerPlayerEntity> nearby=new ArrayList<ServerPlayerEntity>();
        for (ServerPlayerEntity p:server.getPlayers()) {
            if (!p.isDisconnected() && p.squaredDistanceTo(center)<=maxDistSq) nearby.add(p);
        }
        if (nearby.isEmpty()) return;
        for (CardVfx.Event ev:events) {
            if (ev==null || ev.preset==null) continue;
            for (ServerPlayerEntity p:nearby) {
                BallSportsServices.PLATFORM.sendToPlayer(p,VFX,buf -> {
                    buf.writeBlockPos(pos);
                    buf.writeByte(ev.preset.ordinal());
                    buf.writeByte(ev.actorSeat);
                    buf.writeByte(ev.targetSeat);
                    buf.writeByte(ev.seatMask);
                    buf.writeByte(ev.colorIndex);
                    buf.writeByte(ev.direction);
                });
            }
        }
    }

    private void changed(boolean resetClock,CardVoiceRouter.Context before,CardVfx.Context vfxBefore) {
        boolean[] maidMask=new boolean[rules.seats()];
        for (int i=0;i<maidMask.length;i++) maidMask[i]=maidSeat(i);
        if (round.steps==0) {
            unoShoutedMask = 0;
            sound(SoundEvents.ITEM_BOOK_PAGE_TURN,.65f,.82f);
            pickup(-1,round instanceof UnoRound?7:0);
            voiceTracker.reset();
            emitVoice(CardVoiceRouter.onStart(round,maidMask));
        } else {
            if (round instanceof UnoRound) {
                UnoRound uno=(UnoRound)round;
                if (uno.drawCount>0) pickup(uno.drawSeat,uno.drawCount);
            } else if (round instanceof LandlordRound && vfxBefore!=null
                    && vfxBefore.beforePhase==CardRound.Phase.AUCTION && round.phase==CardRound.Phase.TRICK) {
                pickup(round.button,round.bottom.size());
            }
            actionFeedback();
            emitVoice(CardVoiceRouter.onStep(round,before,maidMask));
            emitVfx(CardVfx.resolveStep(round,vfxBefore));
        }
        if (round.done()) {
            resultAt=world.getTime()+12;
            lastRoundVirtualAiMask=virtualAiMask;
            virtualAiMask=0;
            Map<UUID,Integer> deposits=vault.snapshot();
            checkAttendance();
            Map<UUID,Integer> awards=vault.finish(rules.wagering()?owners:new UUID[8],round.net,
                    rules.multiplier(),forfeited,deposits.size()<round.net.length?budget():null,clock());
            for (int i=0;i<rules.seats();i++)
                itemNet[i]=owners[i]==null?0:awards.getOrDefault(owners[i],0)-deposits.getOrDefault(owners[i],0);
            if (rules.game()==CardRules.Game.BLACKJACK) shoe.addAll(round.deck);
            deadline=0;
            idle=world.getTime()+2400;
            grantCardRoundAdvancements();
            deliver(awards);
        } else {
            if (resetClock) {
                deadline=world.getTime()+600;
                thinkAt=world.getTime()+rules.speed().delay(RANDOM);
            } else if (thinkAt<=world.getTime()) {
                thinkAt=world.getTime()+Math.max(CardDisplay.PREVIEW,rules.speed().min/2);
            }
            catcher=-1;
            jumper=-1;
            if (round instanceof UnoRound) {
                UnoRound uno=(UnoRound)round;
                if (uno.vulnerable>=0) {
                    for (int j=0;j<rules.seats();j++) {
                        int i=(round.actor()+j)%rules.seats();
                        if (aiSeat(i) && round.legal(i).contains(CardRound.Action.CATCH) && CardAi.catches(rules.maidTier(),RANDOM)) {
                            catcher=i;
                            catchAt=world.getTime()+28;
                            break;
                        }
                    }
                }
                if (uno.challengeTarget<0 && uno.drawnIndex<0 && rules.value(CardRules.Rule.JUMP_IN)>0) {
                    for (int j=1;j<rules.seats();j++) {
                        int i=(round.actor()+j)%rules.seats();
                        if (aiSeat(i) && round.legal(i).contains(CardRound.Action.JUMP) && CardAi.jumps(rules.maidTier(),RANDOM)) {
                            jumper=i;
                            jumpAt=world.getTime()+24;
                            break;
                        }
                    }
                }
            }
            sync();
        }
    }

    private ServerPlayerEntity advPlayer(int seat) {
        if (seat < 0 || seat >= owners.length || owners[seat] == null || !(world instanceof ServerWorld)) {
            return null;
        }
        ServerWorld sw = (ServerWorld) world;
        return sw.getServer() == null ? null : sw.getServer().getPlayerManager().getPlayer(owners[seat]);
    }

    private boolean hasBoardMaid(int mask) {
        for (int i = 0; i < 4; i++) {
            if ((mask & (1 << i)) != 0 && maidSeat(i)) {
                return true;
            }
        }
        return false;
    }

    private void grantBoardWinAdvancement(int mask, int winnerSeat, String winAdvId) {
        ServerPlayerEntity winner = advPlayer(winnerSeat);
        if (winner != null) {
            io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(winner, winAdvId);
        }
        if (hasBoardMaid(mask)) {
            for (int i = 0; i < 4; i++) {
                if ((mask & (1 << i)) != 0) {
                    ServerPlayerEntity p = advPlayer(i);
                    if (p != null) {
                        io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(p, "maid_sparring");
                    }
                }
            }
        }
    }

    private void grantPartyAdvancements() {
        if (party.phase == StarlightParty.STAR) {
            ServerPlayerEntity starPlayer = advPlayer(party.turn);
            if (starPlayer != null) {
                io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(starPlayer, "party_first_star");
            }
        } else if (party.phase == StarlightParty.PRIZE) {
            for (int i = 0; i < 4; i++) {
                if (party.has(i) && party.arena.place(i) == 0) {
                    ServerPlayerEntity p = advPlayer(i);
                    if (p != null) {
                        io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(p, "party_minigame_win");
                    }
                }
            }
        } else if (party.phase == StarlightParty.WON) {
            boolean hasMaid = hasBoardMaid(party.mask);
            for (int i = 0; i < 4; i++) {
                if (!party.has(i)) continue;
                ServerPlayerEntity p = advPlayer(i);
                if (p == null) continue;
                if (party.stars[i] > 0) {
                    io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(p, "party_first_star");
                }
                if (party.rank(i) == 0) {
                    io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(p, "party_superstar");
                }
                if (hasMaid) {
                    io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(p, "maid_sparring");
                }
            }
        }
    }

    private void grantCardRoundAdvancements() {
        if (round == null) return;
        boolean hasMaid = false;
        int seats = rules.seats();
        for (int i = 0; i < seats; i++) {
            if (maidSeat(i)) {
                hasMaid = true;
                break;
            }
        }
        CardRules.Game game = rules.game();
        for (int i = 0; i < seats; i++) {
            ServerPlayerEntity p = advPlayer(i);
            if (p == null) continue;
            if (hasMaid) {
                io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(p, "maid_sparring");
            }
            if (game == CardRules.Game.DOU_DIZHU && i < round.net.length && round.net[i] > 0) {
                io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(p, "card_landlord_win");
            } else if (game == CardRules.Game.BLACKJACK && i >= 1 && i < round.net.length) {
                boolean natural = i < round.hands.size() && DealerRound.natural(round.hands.get(i));
                if (round.net[i] > 0 || natural) {
                    io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(p, "card_blackjack_win");
                }
            } else if (game == CardRules.Game.UNO && i < round.net.length) {
                if (io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.isUnoWinEligible(
                        true, round.net[i], (unoShoutedMask & (1 << i)) != 0)) {
                    io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(p, "card_uno_win");
                }
            }
        }
    }

    private void sendView(int i) {
        if (round==null || owners[i]==null) return;
        ServerPlayerEntity player=online(i);
        if (player==null || player.isDisconnected()) return;
        sendPacket(player,CardSnapshot.encode(round.recipient(i)));
    }

    private void updateWatchers(boolean force) {
        if ((round==null || !rules.spectators()) && watchers.isEmpty()) return;
        java.util.Set<ServerPlayerEntity> nearby=new java.util.HashSet<>();
        int[] data=null;
        if (round!=null && rules.spectators()) {
            ServerWorld level=(ServerWorld)world;
            for (ServerPlayerEntity player:level.getChunkManager().threadedAnvilChunkStorage
                    .getPlayersWatchingChunk(new net.minecraft.util.math.ChunkPos(pos),false)) {
                // A disconnected or temporarily dismounted participant still owns the seat.
                // Active read-only spectators strictly receive public redacted views only, never open hands.
                if (seat(player.getUuid())>=0 || isSpectating(player.getUuid())
                        || player.squaredDistanceTo(Vec3d.ofCenter(pos))>24*24) continue;
                nearby.add(player);
                if (force || !watchers.contains(player)) {
                    if (data==null) data=CardSnapshot.encode(round.recipient(-1));
                    sendPacket(player,data);
                }
            }
        }
        for (ServerPlayerEntity player:watchers)
            if (!nearby.contains(player) && player.getWorld()==world && !player.isDisconnected())
                sendPacket(player,new int[0]);
        watchers.clear();
        watchers.addAll(nearby);
    }

    private void sendPacket(ServerPlayerEntity player,int[] data) {
        BallSportsServices.PLATFORM.sendToPlayer(player,VIEW,buf -> {
            buf.writeBlockPos(pos);
            buf.writeInt(revision);
            buf.writeIntArray(data);
        });
    }

    public boolean beginRound() {
        if (!(world instanceof ServerWorld) || recover || progress(0)<1 || playing) return false;
        for (int i=0;i<rules.seats();i++) if (ready(i) && online(i)!=null) {
            start(online(i));
            return playing;
        }
        return false;
    }

    /** Engines convert their chip balances and rule multipliers to whole stake items. */
    public interface Settlement {
        Map<UUID, Integer> payouts(CardRules rules, Map<UUID, Integer> deposits);
    }

    public void settleChips(Settlement settlement) {
        if (!(world instanceof ServerWorld) || !vault.playing()) return;
        settleRound(settlement.payouts(rules, vault.snapshot()));
    }

    public void settleRound(Map<UUID, Integer> payouts) {
        if (world instanceof ServerWorld) deliver(vault.settle(payouts));
    }

    public void abortRound() {
        if (world instanceof ServerWorld && vault.locked()) {
            ready=0;
            round=null;
            deliver(vault.refund());
        }
    }

    private void deliver(Map<UUID, Integer> claims) {
        markDirty();
        for (Map.Entry<UUID, Integer> claim : claims.entrySet()) {
            ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(claim.getKey());
            for (int left = claim.getValue(); left > 0; left -= stake.getMaxCount()) {
                ItemStack stack = stake.copyWithCount(Math.min(left, stake.getMaxCount()));
                if (player != null && player.isAlive() && !player.isCreative()) player.getInventory().insertStack(stack);
                if (!stack.isEmpty()) {
                    ItemEntity drop = new ItemEntity(world, pos.getX()+.5, pos.getY()+1.25, pos.getZ()+.5, stack);
                    drop.setOwner(claim.getKey());
                    drop.setNeverDespawn();
                    drop.setInvulnerable(true);
                    world.spawnEntity(drop);
                }
            }
        }
        sync();
    }

    private void checkAttendance() {
        for (int i=0;i<rules.seats();i++) if (owners[i]!=null) {
            ServerPlayerEntity p=online(i);
            if (!mounted(p) || rules.wagering() && p.isCreative() || p.isDisconnected()) {
                absent|=1<<i;
                forfeited|=1<<i;
            }
        }
    }

    @Override public void markRemoved() {
        clearAllSpectators(CardTableSpectators.REASON_TABLE_RESET);
        if (pause.paused()) parked.park(this);
        watchers.clear();
        super.markRemoved();
    }

    private boolean hasNoOccupants() {
        for (int i = 0; i < owners.length; i++) {
            if (owners[i] != null || maids[i] != null) return false;
        }
        return true;
    }

    private boolean isFullyIdle() {
        return !playing && !locked && !pendingParts && !recover
                && party == null && mono == null && air == null && folios == null && round == null
                && morphStartTick < 0 && resultAt < 0 && cues.isEmpty() && spectators.isEmpty() && hasNoOccupants();
    }

    public static void serverTick(World world, BlockPos pos, BlockState state, CardTableBlockEntity table) {
        if (!(world instanceof ServerWorld) || !world.isChunkLoaded(pos)) return;
        if (table.parked.restore((ServerWorld) world, table)) return;
        long now = world.getTime();
        if (!table.firstTick && table.isFullyIdle()) {
            if (io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.isPhaseTick(now, pos, 40)
                    && table.refreshSeats()) {
                table.sync();
            }
            return;
        }
        if (table.updatePause(true)) {
            if (io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.isPhaseTick(now, pos, 10)) {
                table.tickSpectators((ServerWorld) world, now);
                if (!table.board()) table.updateWatchers(false);
            }
            return;
        }
        boolean phase10 = io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.isPhaseTick(now, pos, 10);
        if ((table.firstTick || phase10) && table.refreshSeats()) table.sync();
        if (table.firstTick || (table.pendingParts && phase10)) table.syncShapeState();
        table.firstTick=false;
        if (phase10) table.tickSpectators((ServerWorld) world, now);
        if (!table.board() && phase10) table.updateWatchers(false);
        if (phase10) table.reconcileMaidSeats((ServerWorld)world);
        if (table.recover) {
            table.recover = false;
            table.abortRound();
        }
        if (table.morphStartTick >= 0 && table.progress(0) >= 1) {
            table.morphStartTick = -1;
            world.playSound(null, pos, SoundEvents.BLOCK_BARREL_CLOSE, SoundCategory.BLOCKS, .55f, 1.1f);
        }
        table.playCues();
        if (table.folios!=null) { table.foliosTick(); return; }
        if (table.party!=null) { table.partyTick(); return; }
        if (table.mono!=null) { table.monoTick(); return; }
        if (table.air!=null) { table.airTick(); return; }
        if (table.round!=null && table.gestureSeat>=0 && table.throwing && world.getTime()-table.gestureTick==8)
            table.sound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON,.42f,1.6f);
        if (world.getTime()==table.resultAt && table.round!=null && table.round.done()) {
            boolean natural=table.rules.game()==CardRules.Game.BLACKJACK
                    && table.round.hands.stream().anyMatch(DealerRound::natural);
            table.sound(natural?SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value():SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP,
                    .55f,natural?1.6f:1.15f);
        }
        if (table.playing && table.round!=null) {
            table.checkAttendance();
            if (world.getTime()%5==0 && table.sanitizeSeats()) table.sync();
            if (table.syncHost(true)) table.sync();
            if (table.rules.wagering() && table.vault.size()>0) for (int i=0;i<table.rules.seats();i++)
                if (table.owners[i]==null && !table.virtualAiSeat(i) && (!table.maidSeat(i) || !table.mounted(((ServerWorld)world).getEntity(table.maids[i])))) {
                    table.stopTable();
                    return;
                }
            int actor=table.round.actor();
            if (table.catcher>=0 && world.getTime()>=table.catchAt && table.aiSeat(table.catcher)
                    && table.round.legal(table.catcher).contains(Action.CATCH)) {
                int seat=table.catcher;
                table.catcher=-1;
                table.protect(()->table.playMaid(seat,new CardAi.Move(CardRound.Action.CATCH,0)));
            } else if (table.jumper>=0 && world.getTime()>=table.jumpAt && table.aiSeat(table.jumper)
                    && table.round.legal(table.jumper).contains(Action.JUMP)) {
                int seat=table.jumper;
                table.jumper=-1;
                table.protect(()->table.playMaid(seat,new CardAi.Move(CardRound.Action.JUMP,0)));
            } else if (table.aiSeat(actor)) {
                if (now >= table.thinkAt
                        && io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.tryAcquireHeavyAiSlot(now))
                    table.protect(()->table.playMaid(actor,new CardAi(table.rules,table.round.view(actor),table.rules.maidTier(),RANDOM).decide()));
            } else if (world.getTime()>=table.deadline || world.getTime()%6==0
                    && ((table.absent & 1<<actor)!=0 || table.online(actor)==null)) {
                table.protect(() -> {
                    CardVoiceRouter.Context ctx=CardVoiceRouter.Context.capture(table.round,actor);
                    CardVfx.Context vfxCtx=CardVfx.Context.capture(table.round,actor,0);
                    int before=table.round.steps;
                    if (table.owners[actor]==null && !table.rules.wagering()
                            && table.round.legal(actor).contains(CardRound.Action.CALL)) {
                        table.round.act(actor,CardRound.Action.CALL,0);
                    } else table.round.timeout();
                    if (before==table.round.steps) table.cancel();
                    else table.changed(true,ctx,vfxCtx);
                });
            }
        } else if (io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.isPhaseTick(now, pos, 5)) {
            boolean removed=table.sanitizeSeats();
            for (int i=0;i<table.rules.seats();i++) if (table.owners[i]!=null
                    && table.ready!=0 && world.getTime()>=table.idle) {
                table.owners[i]=null;
                table.ready&=~(1<<i);
                table.itemNet[i]=0;
                removed=true;
            }
            if (removed) {
                table.syncHost(true);
                table.cancel();
            }
        }
    }

    private boolean pendingParts;

    private void syncShapeState() {
        if (world != null && !world.isClient) {
            pendingParts = !LoadedArea.loaded(world, new net.minecraft.util.math.Box(pos).expand(2,0,2));
            if (!pendingParts) CardTableBlock.syncShapeState(world, pos, this);
        }
    }

    private void sync() {
        if (board() && world instanceof ServerWorld) recordBoard();
        revision++;
        locked = vault.locked() || ready!=0;
        playing = folios!=null?folios.active():party!=null?party.active():mono!=null?mono.active():air!=null?air.mask!=0 && air.phase!=AirGame.WON:vault.playing();
        if (playing && !pause.paused()) for (int i=0;i<rules.seats();i++) {
            ServerPlayerEntity p=online(i);
            if (p!=null) playerNames[i]=p.getName().getString();
        }
        publicView=round==null?null:round.view(-1);
        if (folios!=null) {
            foliosPublic=folios.publicSnapshot();
            for (int i=0;i<4;i++) sendFolioView(i);
        }
        if (!board()) {
            updateWatchers(true);
            for (int i=0;i<rules.seats();i++) sendView(i);
        }
        markDirty();
        io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(this);
    }

    private NbtCompound view() {
        NbtCompound tag = new NbtCompound();
        rules.write(tag);
        NbtCompound stakeNbt = new NbtCompound();
        stake.writeNbt(stakeNbt);
        tag.put("stake", stakeNbt);
        tag.putBoolean("fastBoard",fast);
        if (party!=null) tag.putIntArray("partyOptions",new int[]{party.limit,party.initial});
        if (mono!=null) tag.putIntArray("estateOptions",new int[]{mono.initial,mono.salary,mono.limit});
        if (air!=null) tag.putInt("airOptions",air.options);
        if (folios!=null) tag.putIntArray("folioSettings",folios.settings.encode());
        tag.putInt("revision", revision);
        tag.putBoolean("locked", locked);
        tag.putBoolean("playing", playing);
        tag.putInt("virtualAiMask", virtualAiMask);
        tag.putInt("lastRoundVirtualAiMask", lastRoundVirtualAiMask);
        for (int i = 0; i < owners.length; i++) if (owners[i] != null) tag.putUuid("seat"+i, owners[i]);
        if (seatState.host() != null) tag.putUuid("host", seatState.host());
        return tag;
    }

    @Override public boolean copyItemDataRequiresOperator() { return true; }

    @Override public void setStackNbt(ItemStack stack) {
        super.setStackNbt(stack);
        NbtCompound tag = net.minecraft.item.BlockItem.getBlockEntityNbt(stack);
        if (tag != null) {
            tag.remove("vault");
            tag.remove("vaultPos");
            tag.remove("locked");
            tag.remove("playing");
            tag.remove("virtualAiMask");
            tag.remove("lastRoundVirtualAiMask");
            for (int i = 0; i < owners.length; i++) tag.remove("seat"+i);
            tag.remove("host");
        }
    }

    @Override public NbtCompound toInitialChunkDataNbt() {
        NbtCompound tag = view();
        tag.putString("waiting", pause.waiting());
        tag.putLong("pausedAt", pause.time(0));
        if (board() && world!=null) tag.putLongArray("boardFeed",feed.snapshot(world.getTime()));
        if (party!=null) tag.putIntArray("party",party.snapshot());
        if (mono!=null) tag.putIntArray("estate",mono.snapshot());
        if (folios!=null && foliosPublic!=null) tag.putIntArray("folioPublic",foliosPublic.encode());
        if (air!=null) {
            tag.putIntArray("airState",new int[]{air.mask,air.turn,air.phase,air.die,air.sixes,air.moving,air.victims,air.from,air.duration});
            tag.putIntArray("planes",air.planes);
            tag.putIntArray("before",air.before);
            tag.putInt("airRound",air.round);
            tag.putLong("airSince",air.since);
        }
        tag.putInt("cardRound",roundId);
        CardSnapshot.publish(tag,round);
        tag.putInt("ready",ready);
        tag.putLong("deadline",deadline);
        tag.putLong("thinkAt",thinkAt);
        tag.putLong("pickupTick",pickupTick);
        tag.putInt("pickupSeat",pickupSeat);
        tag.putInt("pickupCount",pickupCount);
        tag.putLong("gesture",gestureTick);
        tag.putInt("gestureSeat",gestureSeat);
        tag.putBoolean("throwing",throwing);
        if (round!=null && round.done()) tag.putIntArray("itemNet",itemNet);
        for (int i = 0; i < maids.length; i++) if (maids[i] != null) {
            if (world instanceof ServerWorld && !onChair(((ServerWorld)world).getEntity(maids[i]),i)) continue;
            tag.putUuid("maid"+i, maids[i]);
            tag.putInt("tier"+i,tiers[i]);
            tag.putString("maidName"+i,maidName(i));
        }
        return tag;
    }

    /** Forge 1.20.1 IForgeBlockEntity#getRenderBoundingBox：覆盖牌桌、座椅与悬空手牌扇。 */
    public Box getRenderBoundingBox() {
        return BlockEntityRenderBounds.cardTable(this.getPos());
    }

    @Override public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this, be -> {
            NbtCompound tag = toInitialChunkDataNbt();
            tag.putBoolean("swap",swapping);
            tag.putLong("morphStartTick", morphStartTick);
            tag.putString("fromPreset", fromPreset.name());
            tag.putInt("fromSeatCount", fromSeatCount);
            return tag;
        });
    }

    @Override protected void writeNbt(NbtCompound tag) {
        super.writeNbt(tag);
        if (pause.paused()) parked.write(tag);
        tag.copyFrom(view());
        tag.putLong("vaultPos", pos.asLong());
        vault.write(tag);
    }

    @Override public void readNbt(NbtCompound tag) {
        super.readNbt(tag);
        parked.read(tag);
        pause.receive(tag.getString("waiting"),tag.getLong("pausedAt"));
        CardRules.Game previous=rules.game();
        rules.read(tag);
        fast=tag.getBoolean("fastBoard");
        feed.restore(tag.getLongArray("boardFeed"));
        swapping=tag.getBoolean("swap");
        if (previous!=rules.game()) updateBoard();
        if (party!=null) {
            int[] opts=tag.getIntArray("partyOptions");
            if (opts.length==2 && (opts[0]==5 || opts[0]==10 || opts[0]==15)) {
                party.limit=opts[0];
                party.initial=Math.max(0,Math.min(30,opts[1]));
            }
            System.arraycopy(party.arena.x,0,previousArena.x,0,4);
            System.arraycopy(party.arena.z,0,previousArena.z,0,4);
            party.restore(tag.getIntArray("party"));
        }
        if (mono!=null) {
            int[] opts=tag.getIntArray("estateOptions");
            if (opts.length==3) { mono.initial=opts[0]; mono.salary=opts[1]; mono.limit=opts[2]; }
            mono.restore(tag.getIntArray("estate"));
        }
        if (folios!=null) {
            folios.settings.restore(tag.getIntArray("folioSettings"));
            int[] pub = tag.getIntArray("folioPublic");
            foliosPublic = pub.length == 0 ? null : FolioSyncSnapshot.PublicView.decode(pub);
            if (foliosPublic == null) {
                if (foliosPrivate == null || tag.getInt("revision") >= foliosPrivateVersion) {
                    foliosPrivate = null;
                }
            } else if (!foliosPublic.active && (foliosPrivate == null || foliosPublic.stateSeq >= foliosPrivate.stateSeq)) {
                foliosPrivate = null;
            }
        }
        if (air!=null) {
            if (tag.contains("airOptions")) air.options=tag.getInt("airOptions");
            int[] a=tag.getIntArray("airState");
            if (a.length==9 && tag.getIntArray("planes").length==16 && tag.getIntArray("before").length==16) {
                air.mask=a[0]; air.turn=a[1]; air.phase=a[2]; air.die=a[3]; air.sixes=a[4];
                air.moving=a[5]; air.victims=a[6]; air.from=a[7]; air.duration=a[8];
                air.round=tag.getInt("airRound");
                air.since=tag.getLong("airSince");
                System.arraycopy(tag.getIntArray("planes"),0,air.planes,0,16);
                System.arraycopy(tag.getIntArray("before"),0,air.before,0,16);
            }
        }
        if (!rules.voices()) voiceSubtitle.clear();
        publicView=CardSnapshot.decode(tag.getIntArray("tableView"));
        ready=tag.getInt("ready");
        deadline=tag.getLong("deadline");
        thinkAt=tag.getLong("thinkAt");
        pickupTick=tag.getLong("pickupTick");
        pickupSeat=tag.getInt("pickupSeat");
        pickupCount=tag.getInt("pickupCount");
        gestureTick=tag.getLong("gesture");
        gestureSeat=tag.getInt("gestureSeat");
        throwing=tag.getBoolean("throwing");
        int[] items=tag.getIntArray("itemNet");
        if (items.length==8) System.arraycopy(items,0,itemNet,0,8);
        else Arrays.fill(itemNet,0);
        revision = tag.getInt("revision");
        snapshots.update(revision,tag.getInt("cardRound"),publicView);
        locked = tag.getBoolean("locked");
        playing = tag.getBoolean("playing");
        virtualAiMask = tag.getInt("virtualAiMask");
        lastRoundVirtualAiMask = tag.getInt("lastRoundVirtualAiMask");
        for (int i = 0; i < owners.length; i++) owners[i] = tag.containsUuid("seat"+i) ? tag.getUuid("seat"+i) : null;
        seatState.setHost(tag.containsUuid("host") ? tag.getUuid("host") : null);
        for (int i = 0; i < maids.length; i++) {
            maids[i] = tag.containsUuid("maid"+i) ? tag.getUuid("maid"+i) : null;
            tiers[i]=tag.getInt("tier"+i);
            names[i]=tag.getString("maidName"+i);
        }
        if (viewer!=null) {
            spectatorView(viewer);
            snapshots.result(revision,seat(viewer),publicView);
        }
        stake = ItemStack.fromNbt(tag.getCompound("stake"));
        if (stake.isEmpty()) stake = new ItemStack(Items.EMERALD);
        morphStartTick = tag.contains("morphStartTick") ? tag.getLong("morphStartTick") : -1;
        fromPreset = morphStartTick < 0 ? rules.layout() : CardLayout.valueOf(tag.getString("fromPreset"));
        fromSeatCount = morphStartTick < 0 ? rules.seats() : tag.getInt("fromSeatCount");
        if (tag.contains("vault") && tag.getLong("vaultPos") == pos.asLong()) {
            vault.read(tag);
            recover = vault.locked();
            playing = false;
            locked = recover;
            Arrays.fill(owners,null);
            seatState.clear();
        }
    }
}
