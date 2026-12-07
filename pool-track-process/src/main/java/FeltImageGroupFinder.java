import java.awt.image.BufferedImage;
import java.util.List;

/**
 * An ImageGroupFinder (the original interface) for the pool tracker.
 *
 * Works the same way as the original BinarizingImageGroupFinder: the original ImageBinarizer
 * binarizes the image and the original BinaryGroupFinder finds the groups. The only difference
 * is that FeltFilter clears everything that isn't on the table's felt in between.
 */
public class FeltImageGroupFinder implements ImageGroupFinder {
    private final ImageBinarizer binarizer;
    private final BinaryGroupFinder groupFinder;

    /**
     * @param binarizer   the original ImageBinarizer
     * @param groupFinder the original BinaryGroupFinder
     */
    public FeltImageGroupFinder(ImageBinarizer binarizer, BinaryGroupFinder groupFinder) {
        this.binarizer = binarizer;
        this.groupFinder = groupFinder;
    }

    @Override
    public List<Group> findConnectedGroups(BufferedImage image) {
        int[][] binary = binarizer.toBinaryArray(image);
        FeltFilter.keepOnlyFelt(image, binary);
        return groupFinder.findConnectedGroups(binary);
    }
}
